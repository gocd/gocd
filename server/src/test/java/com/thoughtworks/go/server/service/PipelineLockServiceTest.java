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
package com.thoughtworks.go.server.service;

import com.thoughtworks.go.config.BasicCruiseConfig;
import com.thoughtworks.go.config.CruiseConfig;
import com.thoughtworks.go.config.PipelineConfig;
import com.thoughtworks.go.config.exceptions.EntityType;
import com.thoughtworks.go.config.exceptions.RecordNotFoundException;
import com.thoughtworks.go.domain.Pipeline;
import com.thoughtworks.go.domain.PipelineState;
import com.thoughtworks.go.domain.StageIdentifier;
import com.thoughtworks.go.helper.GoConfigMother;
import com.thoughtworks.go.helper.PipelineConfigMother;
import com.thoughtworks.go.helper.PipelineMother;
import com.thoughtworks.go.listener.ConfigChangedListener;
import com.thoughtworks.go.listener.EntityConfigChangedListener;
import com.thoughtworks.go.server.dao.PipelineStateDao;
import com.thoughtworks.go.server.domain.PipelineLockStatusChangeListener;
import com.thoughtworks.go.server.domain.PipelineLockStatusChangeListener.Event;
import com.thoughtworks.go.server.transaction.AfterCompletionCallback;
import com.thoughtworks.go.util.LogFixture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.event.Level;
import org.springframework.transaction.support.TransactionSynchronization;

import java.util.List;

import static com.thoughtworks.go.config.CaseInsensitiveString.cis;
import static com.thoughtworks.go.util.LogFixture.logFixtureFor;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

public class PipelineLockServiceTest {
    private PipelineLockService pipelineLockService;
    private PipelineStateDao pipelineStateDao;
    private GoConfigService goConfigService;

    @BeforeEach
    public void setup() {
        pipelineStateDao = mock(PipelineStateDao.class);
        goConfigService = mock(GoConfigService.class);
        pipelineLockService = new PipelineLockService(goConfigService, pipelineStateDao);
        pipelineLockService.initialize();
    }

    @Test
    public void shouldLockPipeline() {
        when(goConfigService.isLockable("mingle")).thenReturn(true);

        Pipeline pipeline = PipelineMother.firstStageBuildingAndSecondStageScheduled("mingle", List.of("dev", "ft"), List.of("test"));
        pipelineLockService.lockIfNeeded(pipeline);
        verify(pipelineStateDao).lockPipeline(eq(pipeline), any());
    }

    @Test
    public void shouldNotLockPipelineWhenNotLockable() {
        when(goConfigService.isLockable("mingle")).thenReturn(false);

        Pipeline pipeline = PipelineMother.firstStageBuildingAndSecondStageScheduled("mingle", List.of("dev", "ft"), List.of("test"));
        pipelineLockService.lockIfNeeded(pipeline);
        verify(pipelineStateDao, never()).lockPipeline(pipeline);
    }

    @Test
    public void shouldKnowIfPipelineIsLocked() {
        String pipelineName = "mingle";
        PipelineState pipelineState = new PipelineState(pipelineName, new StageIdentifier(pipelineName, 1, "1", "stage", "1"));
        pipelineState.lock(1);
        when(pipelineStateDao.pipelineStateFor(pipelineName)).thenReturn(pipelineState);

        assertThat(pipelineLockService.isLocked(pipelineName)).isTrue();
        assertThat(pipelineLockService.isLocked("twist")).isFalse();
    }

    @Test
    public void shouldUnlockPipelineIrrespectiveOfItBeingLockable() {
        pipelineLockService.unlock("mingle");
        verify(pipelineStateDao).unlockPipeline(eq("mingle"), any());
    }

    @Test
    public void shouldAllowStageFromCurrentPipelineToBeScheduled() {
        Pipeline pipeline = PipelineMother.firstStageBuildingAndSecondStageScheduled("mingle", List.of("dev", "ft"), List.of("test"));

        when(pipelineStateDao.pipelineStateFor("mingle")).thenReturn(new PipelineState(pipeline.getName(), pipeline.getStages().getFirst().getIdentifier()));
        when(goConfigService.isLockable(pipeline.getName())).thenReturn(true);

        pipelineLockService.lockIfNeeded(pipeline);
        assertThat(pipelineLockService.canScheduleStageInPipeline(pipeline.getIdentifier())).isTrue();
    }

    @Test
    public void shouldNotAllowStageFromLockedPipelineToBeScheduled() {
        Pipeline pipeline = PipelineMother.firstStageBuildingAndSecondStageScheduled("mingle", List.of("dev", "ft"), List.of("test"));

        PipelineState pipelineState = new PipelineState(pipeline.getName(), new StageIdentifier(pipeline.getName(), 9999, "1.2.9999", "stage", "1"));
        pipelineState.lock(1);
        when(pipelineStateDao.pipelineStateFor("mingle")).thenReturn(pipelineState);
        when(goConfigService.isLockable(pipeline.getName())).thenReturn(true);

        pipelineLockService.lockIfNeeded(pipeline);
        assertThat(pipelineLockService.canScheduleStageInPipeline(pipeline.getIdentifier())).isFalse();
    }

    @Test
    public void shouldAllowStageFromAnotherPipelineIfThePipelineIsNotLockabler() {
        Pipeline pipeline = PipelineMother.firstStageBuildingAndSecondStageScheduled("mingle", List.of("dev", "ft"), List.of("test"));


        when(pipelineStateDao.pipelineStateFor("mingle")).thenReturn(new PipelineState(pipeline.getName(), new StageIdentifier(pipeline.getName(), 9999, "1.2.9999", "stage", "1")));
        when(goConfigService.isLockable(pipeline.getName())).thenReturn(false);

        pipelineLockService.lockIfNeeded(pipeline);
        assertThat(pipelineLockService.canScheduleStageInPipeline(pipeline.getIdentifier())).isTrue();
    }

    @Test
    public void shouldAllowStageFromAnotherPipelineIfThePipelineIsLockable() {
        Pipeline pipeline = PipelineMother.firstStageBuildingAndSecondStageScheduled("mingle", List.of("dev", "ft"), List.of("test"));

        when(pipelineStateDao.pipelineStateFor(pipeline.getName())).thenReturn(null);
        when(goConfigService.isLockable(pipeline.getName())).thenReturn(true);

        pipelineLockService.lockIfNeeded(pipeline);
        assertThat(pipelineLockService.canScheduleStageInPipeline(pipeline.getIdentifier())).isTrue();
    }

    @Test
    public void shouldUnlockAnyCurrentlyLockedPipelinesThatAreNoLongerLockable() {
        CruiseConfig cruiseConfig = mock(BasicCruiseConfig.class);

        when(pipelineStateDao.lockedPipelines()).thenReturn(List.of("mingle", "twist"));
        when(cruiseConfig.hasPipelineNamed(cis("mingle"))).thenReturn(true);
        when(cruiseConfig.isPipelineLockable("mingle")).thenReturn(true);
        when(cruiseConfig.hasPipelineNamed(cis("twist"))).thenReturn(true);
        when(cruiseConfig.isPipelineLockable("twist")).thenReturn(false);
        when(cruiseConfig.getAllPipelineNames()).thenReturn(List.of(cis("mingle"), cis("twist")));

        pipelineLockService.onConfigChange(cruiseConfig);

        verify(pipelineStateDao, never()).unlockPipeline(eq("mingle"), any());
        verify(pipelineStateDao).unlockPipeline(eq("twist"), any());
    }

    @Test
    public void shouldNotUnlockPipelinesNotSeenInConfigSinceStartup() {
        when(pipelineStateDao.lockedPipelines()).thenReturn(List.of("mingle"));

        pipelineLockService.onConfigChange(new BasicCruiseConfig());

        verify(pipelineStateDao, never()).unlockPipeline(any(), any());
    }

    @Test
    public void shouldUnlockPipelineAddedIndividuallyWhenItNoLongerExists() {
        EntityConfigChangedListener<PipelineConfig> changedListener = getPipelineConfigEntityConfigChangedListener();
        changedListener.onEntityConfigChange(PipelineConfigMother.pipelineConfig("mingle"));
        when(pipelineStateDao.lockedPipelines()).thenReturn(List.of("mingle"));

        pipelineLockService.onConfigChange(new BasicCruiseConfig());

        verify(pipelineStateDao).unlockPipeline(eq("mingle"), any());
    }

    @Test
    public void shouldUnlockAnyCurrentlyLockedPipelinesThatNoLongerExist() {
        pipelineLockService.onConfigChange(GoConfigMother.configWithPipelines("mingle", "twist"));
        CruiseConfig cruiseConfig = mock(BasicCruiseConfig.class);

        when(pipelineStateDao.lockedPipelines()).thenReturn(List.of("mingle", "twist"));
        when(cruiseConfig.hasPipelineNamed(cis("mingle"))).thenReturn(false);
        when(cruiseConfig.isPipelineLockable("mingle")).thenThrow(new RecordNotFoundException(EntityType.Pipeline, "mingle"));
        when(cruiseConfig.hasPipelineNamed(cis("twist"))).thenReturn(true);
        when(cruiseConfig.isPipelineLockable("twist")).thenReturn(false);

        pipelineLockService.onConfigChange(cruiseConfig);

        verify(pipelineStateDao).unlockPipeline(eq("mingle"), any());
        verify(pipelineStateDao).unlockPipeline(eq("twist"), any());
    }

    @SuppressWarnings("unchecked")
    private EntityConfigChangedListener<PipelineConfig> getPipelineConfigEntityConfigChangedListener() {
        ArgumentCaptor<ConfigChangedListener> captor = ArgumentCaptor.forClass(ConfigChangedListener.class);
        doNothing().when(goConfigService).register(captor.capture());
        pipelineLockService.initialize();
        List<ConfigChangedListener> listeners = captor.getAllValues();
        assertThat(listeners.get(1) instanceof EntityConfigChangedListener).isTrue();
        return (EntityConfigChangedListener<PipelineConfig>) listeners.get(1);
    }

    @Test
    public void shouldUnlockCurrentlyLockedPipelineThatIsNoLongerLockableWhenPipelineConfigChanges() {
        EntityConfigChangedListener<PipelineConfig> changedListener = getPipelineConfigEntityConfigChangedListener();
        PipelineConfig pipelineConfig = mock(PipelineConfig.class);

        when(pipelineStateDao.lockedPipelines()).thenReturn(List.of("locked_pipeline", "other_pipeline"));
        when(pipelineConfig.isLockable()).thenReturn(false);
        when(pipelineConfig.name()).thenReturn(cis("locked_pipeline"));

        changedListener.onEntityConfigChange(pipelineConfig);

        verify(pipelineStateDao, never()).unlockPipeline(eq("other_pipeline"), any());
        verify(pipelineStateDao).unlockPipeline(eq("locked_pipeline"), any());
    }

    @Test
    public void shouldNotUnlockCurrentlyLockedPipelineThatContinuesToBeLockableWhenPipelineConfigChanges() {
        EntityConfigChangedListener<PipelineConfig> changedListener = getPipelineConfigEntityConfigChangedListener();
        PipelineConfig pipelineConfig = mock(PipelineConfig.class);

        when(pipelineStateDao.lockedPipelines()).thenReturn(List.of("locked_pipeline"));
        when(pipelineConfig.isLockable()).thenReturn(true);
        when(pipelineConfig.name()).thenReturn(cis("locked_pipeline"));

        changedListener.onEntityConfigChange(pipelineConfig);

        verify(pipelineStateDao, never()).unlockPipeline("locked_pipeline");
    }

    @Test
    public void shouldRegisterItselfAsAConfigChangeListener() {
        verify(goConfigService).register(pipelineLockService);
    }

    @Test
    public void shouldNotifyListenersAfterPipelineIsLocked() {
        when(goConfigService.isLockable("pipeline1")).thenReturn(true);
        doAnswer(invocation -> {
            AfterCompletionCallback callback = invocation.getArgument(1);
            callback.execute(TransactionSynchronization.STATUS_COMMITTED);
            return null;
        }).when(pipelineStateDao).lockPipeline(any(), any());

        PipelineLockStatusChangeListener lockStatusChangeListener = mock(PipelineLockStatusChangeListener.class);

        Pipeline pipeline = PipelineMother.firstStageBuildingAndSecondStageScheduled("pipeline1", List.of("stage1", "stage2"), List.of("job1"));
        pipelineLockService.registerListener(lockStatusChangeListener);
        pipelineLockService.lockIfNeeded(pipeline);

        verify(lockStatusChangeListener).lockStatusChanged(Event.lock("pipeline1"));
    }

    @Test
    public void shouldNotNotifyListenersIfLockFails() {
        when(goConfigService.isLockable("pipeline1")).thenReturn(true);
        doAnswer(invocation -> {
            AfterCompletionCallback callback = invocation.getArgument(1);
            callback.execute(TransactionSynchronization.STATUS_ROLLED_BACK);
            return null;
        }).when(pipelineStateDao).lockPipeline(any(), any());

        PipelineLockStatusChangeListener lockStatusChangeListener = mock(PipelineLockStatusChangeListener.class);

        Pipeline pipeline = PipelineMother.firstStageBuildingAndSecondStageScheduled("pipeline1", List.of("stage1", "stage2"), List.of("job1"));
        pipelineLockService.registerListener(lockStatusChangeListener);
        pipelineLockService.lockIfNeeded(pipeline);

        verifyNoInteractions(lockStatusChangeListener);
    }

    @Test
    public void shouldNotifyListenersAfterPipelineIsUnlocked() {
        PipelineLockStatusChangeListener lockStatusChangeListener = mock(PipelineLockStatusChangeListener.class);
        doAnswer(invocation -> {
            AfterCompletionCallback callback = invocation.getArgument(1);
            callback.execute(TransactionSynchronization.STATUS_COMMITTED);
            return null;
        }).when(pipelineStateDao).unlockPipeline(eq("pipeline1"), any());

        pipelineLockService.registerListener(lockStatusChangeListener);
        pipelineLockService.unlock("pipeline1");

        verify(lockStatusChangeListener).lockStatusChanged(Event.unLock("pipeline1"));
    }

    @Test
    public void shouldNotNotifyListenersIfUnlockFails() {
        PipelineLockStatusChangeListener lockStatusChangeListener = mock(PipelineLockStatusChangeListener.class);
        doAnswer(invocation -> {
            AfterCompletionCallback callback = invocation.getArgument(1);
            callback.execute(TransactionSynchronization.STATUS_ROLLED_BACK);
            return null;
        }).when(pipelineStateDao).unlockPipeline(eq("pipeline1"), any());

        pipelineLockService.registerListener(lockStatusChangeListener);
        pipelineLockService.unlock("pipeline1");

        verifyNoInteractions(lockStatusChangeListener);
    }

    @Test
    public void shouldNotifyListenersAfterPipelineIsUnlockedUponConfigChange() {
        pipelineLockService.onConfigChange(GoConfigMother.configWithPipelines("pipeline1"));
        PipelineLockStatusChangeListener lockStatusChangeListener = mock(PipelineLockStatusChangeListener.class);
        CruiseConfig cruiseConfig = mock(BasicCruiseConfig.class);

        when(pipelineStateDao.lockedPipelines()).thenReturn(List.of("pipeline1"));
        when(cruiseConfig.hasPipelineNamed(cis("pipeline1"))).thenReturn(false);
        when(cruiseConfig.isPipelineLockable("pipeline1")).thenThrow(new RecordNotFoundException(EntityType.Pipeline, "pipeline1"));
        doAnswer(invocation -> {
            AfterCompletionCallback callback = invocation.getArgument(1);
            callback.execute(TransactionSynchronization.STATUS_COMMITTED);
            return null;
        }).when(pipelineStateDao).unlockPipeline(eq("pipeline1"), any());

        pipelineLockService.registerListener(lockStatusChangeListener);
        pipelineLockService.onConfigChange(cruiseConfig);

        verify(lockStatusChangeListener).lockStatusChanged(Event.unLock("pipeline1"));
    }

    @Test
    public void shouldLogAndIgnoreAnyExceptionsWhileNotifyingListeners() {
        PipelineLockStatusChangeListener listener1 = mock(PipelineLockStatusChangeListener.class);
        PipelineLockStatusChangeListener listener2 = mock(PipelineLockStatusChangeListener.class, "ListenerWhichFails");
        doThrow(new RuntimeException("Ouch.")).when(listener2).lockStatusChanged(org.mockito.ArgumentMatchers.any());
        PipelineLockStatusChangeListener listener3 = mock(PipelineLockStatusChangeListener.class);
        doAnswer(invocation -> {
            AfterCompletionCallback callback = invocation.getArgument(1);
            callback.execute(TransactionSynchronization.STATUS_COMMITTED);
            return null;
        }).when(pipelineStateDao).unlockPipeline(eq("pipeline1"), any());

        try (LogFixture logFixture = logFixtureFor(PipelineLockService.class, Level.WARN)) {

            pipelineLockService.registerListener(listener1);
            pipelineLockService.registerListener(listener2);
            pipelineLockService.registerListener(listener3);
            pipelineLockService.unlock("pipeline1");

            assertTrue(logFixture.contains(Level.WARN, "Failed to notify listener (ListenerWhichFails)"), logFixture.getLog());
        }

        verify(listener1).lockStatusChanged(Event.unLock("pipeline1"));
        verify(listener2).lockStatusChanged(Event.unLock("pipeline1"));
        verify(listener3).lockStatusChanged(Event.unLock("pipeline1"));
    }
}
