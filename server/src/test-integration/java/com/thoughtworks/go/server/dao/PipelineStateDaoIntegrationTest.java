/*
 * Copyright Thoughtworks, Inc.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.thoughtworks.go.server.dao;

import com.thoughtworks.go.config.GoConfigDao;
import com.thoughtworks.go.config.PipelineConfig;
import com.thoughtworks.go.domain.*;
import com.thoughtworks.go.domain.buildcause.BuildCause;
import com.thoughtworks.go.helper.JobInstanceMother;
import com.thoughtworks.go.helper.PipelineMother;
import com.thoughtworks.go.server.caching.GoCache;
import com.thoughtworks.go.server.materials.DependencyMaterialUpdateNotifier;
import com.thoughtworks.go.server.persistence.MaterialRepository;
import com.thoughtworks.go.server.transaction.AfterCompletionCallback;
import com.thoughtworks.go.server.transaction.TransactionTemplate;
import com.thoughtworks.go.util.GoConfigFileHelper;
import com.thoughtworks.go.util.TimeProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallbackWithoutResult;
import org.springframework.transaction.support.TransactionSynchronization;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.thoughtworks.go.domain.buildcause.BuildCause.APPROVER_AUTOMATICALLY_TRIGGERED;
import static com.thoughtworks.go.helper.ModificationsMother.modifyOneFile;
import static com.thoughtworks.go.server.dao.DatabaseAccessHelper.assertIsInserted;
import static com.thoughtworks.go.server.dao.DatabaseAccessHelper.assertNotInserted;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = {
        "classpath:/applicationContext-global.xml",
        "classpath:/applicationContext-dataLocalAccess.xml",
        "classpath:/testPropertyConfigurer.xml",
        "classpath:/spring-all-servlet.xml",
})
public class PipelineStateDaoIntegrationTest {

    @Autowired private PipelineStateDao pipelineStateDao;
    @Autowired private PipelineSqlMapDao pipelineSqlMapDao;
    @Autowired private DatabaseAccessHelper dbHelper;
    @Autowired private MaterialRepository materialRepository;
    @Autowired private GoCache goCache;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private GoConfigDao goConfigDao;
    @Autowired private InstanceFactory instanceFactory;
    @Autowired private DependencyMaterialUpdateNotifier notifier;

    @BeforeEach
    public void setup() throws Exception {
        dbHelper.onSetUp();
        goCache.clear();
        GoConfigFileHelper configHelper = new GoConfigFileHelper();
        configHelper.usingCruiseConfigDao(goConfigDao);
        notifier.disableUpdates();
    }

    @AfterEach
    public void teardown() throws Exception {
        notifier.enableUpdates();
        dbHelper.onTearDown();

    }

    @Test
    public void shouldFindLockedPipelinesCaseInsensitively() {
        Pipeline minglePipeline = schedulePipelineWithStages(PipelineMother.twoBuildPlansWithResourcesAndMaterials("mingle", "stage1", "stage2"));
        pipelineStateDao.lockPipeline(minglePipeline);
        PipelineState lockedPipelineState = pipelineStateDao.pipelineStateFor("mingle");
        assertThat(lockedPipelineState.getLockedBy().pipelineIdentifier()).isEqualTo(minglePipeline.getIdentifier());
        assertThat(lockedPipelineState.getLockedByPipelineId()).isEqualTo(minglePipeline.getId());
        assertThat(lockedPipelineState.getLockedByPipelineId()).isNotEqualTo(0L);
        lockedPipelineState = pipelineStateDao.pipelineStateFor("mInGlE");
        assertThat(lockedPipelineState.getLockedBy().pipelineIdentifier()).isEqualTo(minglePipeline.getIdentifier());
        assertThat(lockedPipelineState.getLockedByPipelineId()).isEqualTo(minglePipeline.getId());
        assertThat(lockedPipelineState.getLockedByPipelineId()).isNotEqualTo(0L);
    }

    @Test
    public void shouldBombWhenLockingPipelineThatHasAlreadyBeenLocked() {
        String pipelineName = UUID.randomUUID().toString();
        Pipeline minglePipeline1 = schedulePipelineWithStages(PipelineMother.twoBuildPlansWithResourcesAndMaterials(pipelineName, "defaultStage"));
        Pipeline minglePipeline2 = schedulePipelineWithStages(PipelineMother.twoBuildPlansWithResourcesAndMaterials(pipelineName, "defaultStage"));

        pipelineStateDao.lockPipeline(minglePipeline1);

        assertThat(pipelineStateDao.pipelineStateFor(pipelineName).getLockedBy()).isEqualTo(minglePipeline1.getFirstStage().getIdentifier());

        try {
            pipelineStateDao.lockPipeline(minglePipeline2);
            fail("Should not be able to lock a different instance of an already locked pipeline");
        } catch (Exception e) {
            assertThat(e.getMessage()).isEqualTo(String.format("Pipeline '%s' is already locked (counter = 1)", pipelineName));
        }
    }

    @Test
    public void shouldNotBombWhenLockingTheSamePipelineInstanceThatHasAlreadyBeenLocked() {
        String pipelineName = "pipeline";
        Pipeline minglePipeline1 = schedulePipelineWithStages(PipelineMother.twoBuildPlansWithResourcesAndMaterials(pipelineName, "defaultStage"));

        pipelineStateDao.lockPipeline(minglePipeline1);

        assertThat(pipelineStateDao.pipelineStateFor(pipelineName).getLockedBy()).isEqualTo(minglePipeline1.getFirstStage().getIdentifier());

        try {
            pipelineStateDao.lockPipeline(minglePipeline1);
        } catch (Exception e) {
            fail("Should not bomb trying to lock a locked pipeline instance but got: " + e.getMessage());
        }
    }

    @Test
    public void shouldUnlockPipelineInstance() {
        String pipelineName = UUID.randomUUID().toString();
        Pipeline minglePipeline = schedulePipelineWithStages(PipelineMother.twoBuildPlansWithResourcesAndMaterials(pipelineName, "defaultStage"));
        TestAfterCompletionCallback afterLockCallback = new TestAfterCompletionCallback();

        pipelineStateDao.lockPipeline(minglePipeline, afterLockCallback);
        PipelineState pipelineState = pipelineStateDao.pipelineStateFor(pipelineName);
        assertThat(pipelineState.getLockedBy()).isEqualTo(minglePipeline.getFirstStage().getIdentifier());
        assertThat(pipelineState.getLockedByPipelineId()).isEqualTo(minglePipeline.getId());
        afterLockCallback.assertCalledWithStatus(TransactionSynchronization.STATUS_COMMITTED);

        TestAfterCompletionCallback unlockCallback = new TestAfterCompletionCallback();
        pipelineStateDao.unlockPipeline(pipelineName, unlockCallback);
        PipelineState pipelineState1 = pipelineStateDao.pipelineStateFor(pipelineName);
        assertThat(pipelineState1.getLockedBy()).isNull();
        assertThat(pipelineState1.getLockedByPipelineId()).isEqualTo(0L);
        unlockCallback.assertCalledWithStatus(TransactionSynchronization.STATUS_COMMITTED);
    }

    @Test
    public void shouldNotFindStageHoldingLockOnceUnlocked() {
        Pipeline pipeline = schedulePipelineWithStages(PipelineMother.twoBuildPlansWithResourcesAndMaterials("mingle", "defaultStage"));

        pipelineStateDao.lockPipeline(pipeline);
        assertThat(stageHoldingLock(pipeline)).isEqualTo(pipeline.getFirstStage().getIdentifier());

        pipelineStateDao.unlockPipeline("mingle");
        assertThat(stageHoldingLock(pipeline)).isNull();
    }

    private StageIdentifier stageHoldingLock(Pipeline pipeline) {
        return pipelineStateDao.getSqlMapClientTemplate().queryForObject("lockedPipeline", pipeline.getId());
    }

    @Test
    public void shouldReturnListOfAllLockedPipelines() {
        Pipeline minglePipeline = schedulePipelineWithStages(PipelineMother.twoBuildPlansWithResourcesAndMaterials("mingle", "defaultStage"));
        Pipeline twistPipeline = schedulePipelineWithStages(PipelineMother.twoBuildPlansWithResourcesAndMaterials("twist", "defaultStage"));
        pipelineStateDao.lockPipeline(minglePipeline);
        pipelineStateDao.lockPipeline(twistPipeline);
        List<String> lockedPipelines = pipelineStateDao.lockedPipelines();
        assertThat(lockedPipelines.size()).isEqualTo(2);
        assertThat(lockedPipelines).contains("mingle");
        assertThat(lockedPipelines).contains("twist");

        pipelineStateDao.unlockPipeline("mingle");
        lockedPipelines = pipelineStateDao.lockedPipelines();
        assertThat(lockedPipelines.size()).isEqualTo(1);
        assertThat(lockedPipelines).contains("twist");
    }
    @Test
    public void lockPipeline_shouldEnsureOnlyOneThreadCanLockAPipelineSuccessfully() throws Exception {
        List<Thread> threads = new ArrayList<>();
        final int[] errors = new int[1];
        for (int i = 0; i < 10; i++) {
            JobInstances jobInstances = new JobInstances(JobInstanceMother.completed("job"));
            Stage stage = new Stage("stage-1", jobInstances, "shilpa", null, "auto", new TimeProvider());
            final Pipeline pipeline = PipelineMother.pipeline("mingle", stage);
            pipeline.setCounter(i + 1);
            Thread thread = new Thread(() -> {
                try {
                    pipelineStateDao.lockPipeline(pipeline);
                } catch (Exception e) {
                    errors[0]++;
                }
            }, "thread-" + i);
            threads.add(thread);
            thread.start();
        }
        for (Thread thread : threads) {
            thread.join();
        }
        assertThat(errors[0]).isEqualTo(9);
    }

    private Pipeline schedulePipelineWithStages(PipelineConfig pipelineConfig) {
        BuildCause buildCause = BuildCause.createWithModifications(modifyOneFile(pipelineConfig), "");
        Pipeline pipeline = instanceFactory.createPipelineInstance(pipelineConfig, buildCause,
            new DefaultSchedulingContext(APPROVER_AUTOMATICALLY_TRIGGERED), "md5-test", new TimeProvider());
        assertNotInserted(pipeline.getId());
        savePipeline(pipeline);
        assertIsInserted(pipeline.getId());
        return pipeline;
    }

    private void savePipeline(final Pipeline pipeline) {
        transactionTemplate.execute(new TransactionCallbackWithoutResult() {
            @Override
            protected void doInTransactionWithoutResult(TransactionStatus status) {
                materialRepository.save(pipeline.getBuildCause().getMaterialRevisions());
                pipelineSqlMapDao.saveWithStages(pipeline);
            }
        });
    }

    private static class TestAfterCompletionCallback implements AfterCompletionCallback {

        boolean called = false;
        int status;

        @Override
        public void execute(int status) {
            called = true;
            this.status = status;
        }

        void assertCalledWithStatus(@SuppressWarnings("SameParameterValue") int status) {
            assertTrue(called);
            assertThat(this.status).isEqualTo(status);
        }
    }
}
