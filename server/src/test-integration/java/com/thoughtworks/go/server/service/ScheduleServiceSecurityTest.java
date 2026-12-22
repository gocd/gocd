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

import com.thoughtworks.go.config.GoConfigDao;
import com.thoughtworks.go.domain.Pipeline;
import com.thoughtworks.go.domain.Stage;
import com.thoughtworks.go.fixture.PipelineWithTwoStages;
import com.thoughtworks.go.server.dao.DatabaseAccessHelper;
import com.thoughtworks.go.server.domain.Username;
import com.thoughtworks.go.server.newsecurity.utils.SessionUtils;
import com.thoughtworks.go.server.persistence.MaterialRepository;
import com.thoughtworks.go.server.security.userdetail.GoUserPrincipal;
import com.thoughtworks.go.server.service.result.HttpLocalizedOperationResult;
import com.thoughtworks.go.server.service.result.HttpOperationResult;
import com.thoughtworks.go.server.transaction.TransactionTemplate;
import com.thoughtworks.go.util.GoConfigFileHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.nio.file.Path;

import static com.thoughtworks.go.config.CaseInsensitiveString.cis;
import static java.net.HttpURLConnection.*;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = {
        "classpath:/applicationContext-global.xml",
        "classpath:/applicationContext-dataLocalAccess.xml",
        "classpath:/testPropertyConfigurer.xml",
        "classpath:/spring-all-servlet.xml",
})
public class ScheduleServiceSecurityTest {
    @Autowired private GoConfigDao goConfigDao;
    @Autowired private ScheduleService scheduleService;
    @Autowired private DatabaseAccessHelper dbHelper;
    @Autowired private MaterialRepository materialRepository;
    @Autowired private TransactionTemplate transactionTemplate;

    private PipelineWithTwoStages pipelineFixture;
    private final GoConfigFileHelper configHelper = new GoConfigFileHelper();

    @BeforeEach
    public void setUp(@TempDir Path tempDir) throws Exception {
        configHelper.usingCruiseConfigDao(goConfigDao);
        pipelineFixture = new PipelineWithTwoStages(materialRepository, transactionTemplate, tempDir);
        pipelineFixture.usingConfigHelper(configHelper).usingDbHelper(dbHelper).onSetUp();
    }

    @AfterEach
    public void teardown() throws Exception {
        SessionUtils.unsetCurrentUser();
        pipelineFixture.onTearDown();
    }

    @Test
    public void shouldReturnAppropriateHttpResultIfUserDoesNotHaveOperatePermission() throws Exception {
        configHelper.enableSecurity();
        configHelper.addAdmins("admin");
        configHelper.setOperatePermissionForGroup("defaultGroup", "jez");
        Pipeline pipeline = pipelineFixture.createPipelineWithFirstStagePassedAndSecondStageRunning();
        Username anonymous = new Username(cis("anonymous"));
        HttpLocalizedOperationResult operationResult = new HttpLocalizedOperationResult();
        Stage resultStage = scheduleService.cancelAndTriggerRelevantStages(pipeline.getStages().byName(pipelineFixture.ftStage).getId(), anonymous, operationResult);

        assertThat(resultStage).isNull();
        assertThat(operationResult.isSuccessful()).isFalse();
        assertThat(operationResult.httpCode()).isEqualTo(HTTP_FORBIDDEN);
    }

    @Test
    public void shouldReturnAppropriateHttpResultIfTheStageIsInvalid() throws Exception {
        configHelper.enableSecurity();
        configHelper.setOperatePermissionForGroup("defaultGroup", "jez");
        Username jez = new Username(cis("jez"));
        HttpLocalizedOperationResult operationResult = new HttpLocalizedOperationResult();
        Stage resultStage = scheduleService.cancelAndTriggerRelevantStages(-23L, jez, operationResult);

        assertThat(resultStage).isNull();
        assertThat(operationResult.isSuccessful()).isFalse();
        assertThat(operationResult.httpCode()).isEqualTo(HTTP_NOT_FOUND);
    }

    @Test
    public void shouldNotThrowExceptionIfUserHasOperatePermission() throws Exception {
        configHelper.enableSecurity();
        Username user = SessionUtils.currentUsername();
        configHelper.setOperatePermissionForGroup("defaultGroup", user.getUsername().toString());
        Pipeline pipeline = pipelineFixture.createPipelineWithFirstStagePassedAndSecondStageRunning();

        HttpLocalizedOperationResult operationResult = new HttpLocalizedOperationResult();

        Stage stageForCancellation = pipeline.getStages().byName(pipelineFixture.ftStage);
        Stage resultStage = scheduleService.cancelAndTriggerRelevantStages(stageForCancellation.getId(), user, operationResult);

        assertThat(resultStage).isNotNull();
        assertThat(operationResult.isSuccessful()).isTrue();
        assertThat(operationResult.httpCode()).isEqualTo(HTTP_OK);
    }

    @Test
    public void shouldAllowSuperAdminToCancelRunningStageOfPipelineDeletedFromConfig() throws Exception {
        configHelper.enableSecurity();
        configHelper.addAdmins("admin");
        Pipeline pipeline = pipelineFixture.createPipelineWithFirstStagePassedAndSecondStageRunning();
        configHelper.removePipeline(pipelineFixture.pipelineName);

        HttpLocalizedOperationResult operationResult = new HttpLocalizedOperationResult();
        Stage resultStage = scheduleService.cancelAndTriggerRelevantStages(pipeline.getStages().byName(pipelineFixture.ftStage).getId(), new Username(cis("admin")), operationResult);

        assertThat(resultStage).isNotNull();
        assertThat(operationResult.httpCode()).isEqualTo(HTTP_OK);
    }

    @Test
    public void shouldNotAllowNonAdminToCancelRunningStageOfPipelineDeletedFromConfig() throws Exception {
        configHelper.enableSecurity();
        configHelper.addAdmins("admin");
        configHelper.setOperatePermissionForGroup("defaultGroup", "jez");
        Pipeline pipeline = pipelineFixture.createPipelineWithFirstStagePassedAndSecondStageRunning();
        configHelper.removePipeline(pipelineFixture.pipelineName);

        HttpLocalizedOperationResult operationResult = new HttpLocalizedOperationResult();
        Stage resultStage = scheduleService.cancelAndTriggerRelevantStages(pipeline.getStages().byName(pipelineFixture.ftStage).getId(), new Username(cis("jez")), operationResult);

        assertThat(resultStage).isNull();
        assertThat(operationResult.httpCode()).isEqualTo(HTTP_FORBIDDEN);
    }

    @Test
    public void shouldReturnNotFoundWhenSuperAdminRerunsStageOfPipelineDeletedFromConfig() throws Exception {
        configHelper.enableSecurity();
        configHelper.addAdmins("admin");
        Pipeline pipeline = pipelineFixture.createdPipelineWithAllStagesPassed();
        configHelper.removePipeline(pipelineFixture.pipelineName);
        SessionUtils.setCurrentUser(new GoUserPrincipal("admin", "admin"));

        HttpOperationResult operationResult = new HttpOperationResult();
        Stage resultStage = scheduleService.rerunStage(pipeline.getName(), pipeline.getCounter(), pipelineFixture.devStage, operationResult);

        assertThat(resultStage).isNull();
        assertThat(operationResult.httpCode()).isEqualTo(HTTP_NOT_FOUND);
    }

    @Test
    public void shouldNotAllowNonAdminToRerunStageOfPipelineDeletedFromConfig() throws Exception {
        configHelper.enableSecurity();
        configHelper.addAdmins("admin");
        configHelper.setOperatePermissionForGroup("defaultGroup", "jez");
        Pipeline pipeline = pipelineFixture.createdPipelineWithAllStagesPassed();
        configHelper.removePipeline(pipelineFixture.pipelineName);
        SessionUtils.setCurrentUser(new GoUserPrincipal("jez", "jez"));

        HttpOperationResult operationResult = new HttpOperationResult();
        Stage resultStage = scheduleService.rerunStage(pipeline.getName(), pipeline.getCounter(), pipelineFixture.devStage, operationResult);

        assertThat(resultStage).isNull();
        assertThat(operationResult.httpCode()).isEqualTo(HTTP_FORBIDDEN);
    }

    @Test
    public void shouldReturnNotFoundWhenRerunningStageOfPipelineDeletedFromConfigWithSecurityDisabled() throws Exception {
        Pipeline pipeline = pipelineFixture.createdPipelineWithAllStagesPassed();
        configHelper.removePipeline(pipelineFixture.pipelineName);

        HttpOperationResult operationResult = new HttpOperationResult();
        Stage resultStage = scheduleService.rerunStage(pipeline.getName(), pipeline.getCounter(), pipelineFixture.devStage, operationResult);

        assertThat(resultStage).isNull();
        assertThat(operationResult.httpCode()).isEqualTo(HTTP_NOT_FOUND);
    }
}
