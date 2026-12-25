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
package com.thoughtworks.go.config.update;

import com.thoughtworks.go.config.*;
import com.thoughtworks.go.domain.ConfigErrors;
import com.thoughtworks.go.domain.PipelineGroups;
import com.thoughtworks.go.domain.Task;
import com.thoughtworks.go.domain.config.ConfigurationKey;
import com.thoughtworks.go.domain.config.ConfigurationProperty;
import com.thoughtworks.go.domain.config.ConfigurationValue;
import com.thoughtworks.go.helper.GoConfigMother;
import com.thoughtworks.go.helper.JobConfigMother;
import com.thoughtworks.go.helper.PipelineConfigMother;
import com.thoughtworks.go.server.domain.Username;
import com.thoughtworks.go.server.service.EntityHashingService;
import com.thoughtworks.go.server.service.ExternalArtifactsService;
import com.thoughtworks.go.server.service.GoConfigService;
import com.thoughtworks.go.server.service.SecurityService;

import java.util.Optional;
import com.thoughtworks.go.server.service.result.HttpLocalizedOperationResult;
import com.thoughtworks.go.server.service.result.LocalizedOperationResult;
import com.thoughtworks.go.serverhealth.HealthStateType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.thoughtworks.go.config.CaseInsensitiveString.cis;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class UpdatePipelineConfigCommandTest {

    private EntityHashingService entityHashingService;
    private GoConfigService goConfigService;
    private SecurityService securityService;
    private Username username;
    private HttpLocalizedOperationResult localizedOperationResult;
    private PipelineConfig pipelineConfig;
    private ExternalArtifactsService externalArtifactsService;


    @BeforeEach
    void setUp() {
        entityHashingService = mock(EntityHashingService.class);
        externalArtifactsService = mock(ExternalArtifactsService.class);
        goConfigService = mock(GoConfigService.class);
        securityService = mock(SecurityService.class);
        username = mock(Username.class);
        localizedOperationResult = new HttpLocalizedOperationResult();
        pipelineConfig = PipelineConfigMother.pipelineConfig("p1");
        when(username.getUsername()).thenReturn(cis("Bob"));
    }

    @Test
    void shouldDisallowStaleRequest() {
        UpdatePipelineConfigCommand command = new UpdatePipelineConfigCommand(goConfigService, securityService, entityHashingService,
            pipelineConfig, "group1", username, "stale_digest", localizedOperationResult, externalArtifactsService);

        when(goConfigService.findGroupNameByPipeline(pipelineConfig.name())).thenReturn("group1");
        when(securityService.deniedAdminForGroup(username, "group1")).thenReturn(Optional.empty());
        when(entityHashingService.hashForEntity(pipelineConfig, "group1")).thenReturn("latest_digest");

        BasicCruiseConfig basicCruiseConfig = new BasicCruiseConfig(new BasicPipelineConfigs(pipelineConfig));
        assertThat(command.canContinue(basicCruiseConfig)).isFalse();
    }

    @Test
    void shouldDisallowUpdateIfPipelineEditIsDisAllowed() {
        UpdatePipelineConfigCommand command = new UpdatePipelineConfigCommand(goConfigService, securityService, null,
            pipelineConfig, "", username, "stale_digest", localizedOperationResult, externalArtifactsService);

        when(goConfigService.findGroupNameByPipeline(pipelineConfig.name())).thenReturn("group1");
        when(securityService.deniedAdminForGroup(username, "group1")).thenReturn(Optional.of(SecurityService.Denial.FORBIDDEN));
        assertThat(command.canContinue(mock(CruiseConfig.class))).isFalse();

        HttpLocalizedOperationResult expectedResult = new HttpLocalizedOperationResult();
        expectedResult.forbidden("User 'Bob' does not have permission to edit pipeline with name 'p1'", HealthStateType.forbidden());

        assertThat(localizedOperationResult).isEqualTo(expectedResult);
    }

    @Test
    void shouldInvokeUpdateMethodOfCruiseConfig() {
        UpdatePipelineConfigCommand command = new UpdatePipelineConfigCommand(goConfigService, securityService, null,
            pipelineConfig, "group1", username, "stale_digest", localizedOperationResult, externalArtifactsService);

        CruiseConfig cruiseConfig = mock(CruiseConfig.class);
        when(goConfigService.findGroupNameByPipeline(pipelineConfig.name())).thenReturn("group1");

        command.update(cruiseConfig);
        verify(cruiseConfig).update("group1", pipelineConfig.name().toString(), pipelineConfig);
    }

    @Test
    void shouldEncryptSecurePropertiesOfPipelineConfig() {
        PipelineConfig pipelineConfig = mock(PipelineConfig.class);
        UpdatePipelineConfigCommand command = new UpdatePipelineConfigCommand(goConfigService, securityService, null,
            pipelineConfig, "group1", username, "stale_digest", localizedOperationResult, externalArtifactsService);

        when(pipelineConfig.name()).thenReturn(cis("p1"));
        CruiseConfig preprocessedConfig = mock(CruiseConfig.class);
        when(preprocessedConfig.getPipelineConfigByName(cis("p1"))).thenReturn(mock(PipelineConfig.class));

        command.encrypt(preprocessedConfig);

        verify(pipelineConfig).encryptSecureProperties(eq(preprocessedConfig), any());
    }

    @Test
    void updatePipelineConfigShouldValidateAllExternalArtifacts() {
        PluggableArtifactConfig s3 = mock(PluggableArtifactConfig.class);
        PluggableArtifactConfig docker = mock(PluggableArtifactConfig.class);
        when(goConfigService.artifactStores()).thenReturn(mock(ArtifactStores.class));
        when(goConfigService.findGroupNameByPipeline(cis("P1"))).thenReturn("group");
        ConfigErrors configErrors = new ConfigErrors();
        when(s3.errors()).thenReturn(configErrors);
        when(docker.errors()).thenReturn(configErrors);
        JobConfig job1 = JobConfigMother.jobWithNoResourceRequirement();
        JobConfig job2 = JobConfigMother.jobWithNoResourceRequirement();

        job1.artifactTypeConfigs().add(s3);
        job2.artifactTypeConfigs().add(docker);

        PipelineConfig pipeline = PipelineConfigMother.pipelineConfig("P1", new StageConfig(cis("S1"), new JobConfigs(job1)),
            new StageConfig(cis("S2"), new JobConfigs(job2)));

        UpdatePipelineConfigCommand command = new UpdatePipelineConfigCommand(goConfigService, securityService, null,
            pipeline, "group", username, "stale_digest", localizedOperationResult, externalArtifactsService);

        BasicCruiseConfig preprocessedConfig = GoConfigMother.defaultCruiseConfig();
        preprocessedConfig.addPipelineWithoutValidation("group", pipeline);
        command.isValid(preprocessedConfig);

        verify(externalArtifactsService).validateExternalArtifactConfig(eq(s3), any(), eq(true));
        verify(externalArtifactsService).validateExternalArtifactConfig(eq(docker), any(), eq(true));
    }

    @Test
    void updatePipelineConfigShouldValidateAllFetchExternalArtifactTasks() {
        JobConfig job1 = JobConfigMother.jobWithNoResourceRequirement();
        JobConfig job2 = JobConfigMother.jobWithNoResourceRequirement();

        when(goConfigService.findGroupNameByPipeline(cis("P1"))).thenReturn("group");

        FetchPluggableArtifactTask fetchS3Task = new FetchPluggableArtifactTask(cis("p0"), cis("s0"), cis("j0"), "s3");
        ConfigurationProperty fetchDockerConfigProperty = new ConfigurationProperty(new ConfigurationKey("key1"), new ConfigurationValue("invalid_value"));
        FetchPluggableArtifactTask fetchDockerTask = new FetchPluggableArtifactTask(cis("p0"), cis("s0"), cis("j0"), "docker", fetchDockerConfigProperty);

        job1.addTask(fetchS3Task);
        job2.addTask(fetchDockerTask);

        PipelineConfig pipeline = PipelineConfigMother.pipelineConfig("P1",
            new StageConfig(cis("S1"), new JobConfigs(job1)),
            new StageConfig(cis("S2"), new JobConfigs(job2))
        );

        UpdatePipelineConfigCommand command = new UpdatePipelineConfigCommand(goConfigService, securityService, null,
            pipeline, "group", username, "stale_digest", localizedOperationResult, externalArtifactsService);


        BasicCruiseConfig preprocessedConfig = GoConfigMother.defaultCruiseConfig();
        PipelineConfig preprocessedPipelineConfig = new GoConfigCloner().deepClone(pipeline);
        preprocessedConfig.addPipelineWithoutValidation("group", preprocessedPipelineConfig);

        doAnswer(invocation -> {
            FetchPluggableArtifactTask preprocessedFetchDockerTask = (FetchPluggableArtifactTask) preprocessedPipelineConfig.getStages().get(1).getJobs().getFirst().getTasks().get(1);
            preprocessedFetchDockerTask.getConfiguration().getProperty("key1").addError("key1", "badValue");
            return null;
        }).when(externalArtifactsService).validateFetchExternalArtifactTask(eq(fetchDockerTask), any(PipelineConfig.class), eq(preprocessedConfig));

        command.isValid(preprocessedConfig);

        verify(externalArtifactsService, times(2)).validateFetchExternalArtifactTask(any(), any(PipelineConfig.class), eq(preprocessedConfig));

        // Verify errors are copied to the config we are applying
        assertThat(fetchDockerConfigProperty.getAllErrors())
            .singleElement()
            .satisfies(configErrors -> {
                assertThat(configErrors.size()).isEqualTo(1);
                assertThat(configErrors).containsEntry("key1", List.of("badValue"));
            });
    }

    @Test
    void shouldAddGroupWithPipelineAndRemoveItFromPreviousIfTheSpecifiedGroupDoesNotExist() {

        CruiseConfig cruiseConfig = mock(CruiseConfig.class);
        BasicPipelineConfigs pipelineConfigs = new BasicPipelineConfigs("group1", new Authorization(), pipelineConfig);
        PipelineGroups pipelineGroups = new PipelineGroups(pipelineConfigs);

        when(goConfigService.findGroupNameByPipeline(pipelineConfig.name())).thenReturn("group1");
        when(cruiseConfig.findGroup("group1")).thenReturn(pipelineConfigs);
        when(cruiseConfig.getGroups()).thenReturn(pipelineGroups);

        assertThat(pipelineGroups.hasGroup("updated_group")).isFalse();

        UpdatePipelineConfigCommand command = new UpdatePipelineConfigCommand(goConfigService, securityService, null,
            pipelineConfig, "updated_group", username, "stale_digest", localizedOperationResult, externalArtifactsService);

        command.update(cruiseConfig);
        verify(cruiseConfig).update("group1", pipelineConfig.name().toString(), pipelineConfig);

        assertThat(pipelineGroups.findGroup("group1").size()).isEqualTo(0);
        assertThat(pipelineGroups.hasGroup("updated_group")).isTrue();
        assertThat(pipelineGroups.findGroup("updated_group").size()).isEqualTo(1);
    }

    @Test
    void shouldNotAllowToContinueIfTheUserIsNotAnAdminOnTheNewGroup() {
        CruiseConfig cruiseConfig = mock(CruiseConfig.class);
        BasicPipelineConfigs pipelineConfigs = new BasicPipelineConfigs("group1", new Authorization(), pipelineConfig);
        BasicPipelineConfigs pipelineConfigs1 = new BasicPipelineConfigs("group2", new Authorization());
        PipelineGroups pipelineGroups = new PipelineGroups(pipelineConfigs, pipelineConfigs1);

        when(goConfigService.findGroupNameByPipeline(pipelineConfig.name())).thenReturn("group1");
        when(securityService.deniedAdminForGroup(username, "group1")).thenReturn(Optional.empty());
        when(goConfigService.groups()).thenReturn(pipelineGroups);
        when(securityService.deniedAdminForGroup(username, "group2")).thenReturn(Optional.of(SecurityService.Denial.FORBIDDEN));

        UpdatePipelineConfigCommand command = new UpdatePipelineConfigCommand(goConfigService, securityService, entityHashingService,
            pipelineConfig, "group2", username, "digest", localizedOperationResult, externalArtifactsService);

        boolean canContinue = command.canContinue(cruiseConfig);

        assertThat(canContinue).isFalse();

        HttpLocalizedOperationResult expectedResult = new HttpLocalizedOperationResult();
        expectedResult.forbidden("User 'Bob' does not have permission to edit pipeline group with name 'group2'", HealthStateType.forbidden());

        assertThat(localizedOperationResult).isEqualTo(expectedResult);
    }

    @Test
    void shouldNotAllowGroupAdminToMovePipelineToGroupWhichDoesNotExist() {
        moveToGroupWhichDoesNotExist();
        when(securityService.deniedAdminForGroup(username, "new-group")).thenReturn(Optional.of(SecurityService.Denial.FORBIDDEN));

        UpdatePipelineConfigCommand command = new UpdatePipelineConfigCommand(goConfigService, securityService, entityHashingService,
            pipelineConfig, "new-group", username, "digest", localizedOperationResult, externalArtifactsService);

        assertThat(command.canContinue(new BasicCruiseConfig(new BasicPipelineConfigs(pipelineConfig)))).isFalse();
        assertThat(localizedOperationResult.httpCode()).isEqualTo(403);
        assertThat(localizedOperationResult.message()).isEqualTo("User 'Bob' does not have permission to edit pipeline group with name 'new-group'");
    }

    @Test
    void shouldAllowSystemAdminToMovePipelineToGroupWhichDoesNotExist() {
        moveToGroupWhichDoesNotExist();
        when(securityService.hasAdminPermission(username)).thenReturn(true);

        UpdatePipelineConfigCommand command = new UpdatePipelineConfigCommand(goConfigService, securityService, entityHashingService,
            pipelineConfig, "new-group", username, "digest", localizedOperationResult, externalArtifactsService);

        assertThat(command.canContinue(new BasicCruiseConfig(new BasicPipelineConfigs(pipelineConfig)))).isTrue();
    }

    private void moveToGroupWhichDoesNotExist() {
        when(goConfigService.findGroupNameByPipeline(pipelineConfig.name())).thenReturn("group1");
        when(goConfigService.groups()).thenReturn(new PipelineGroups(new BasicPipelineConfigs("group1", new Authorization(), pipelineConfig)));
        when(securityService.deniedAdminForGroup(username, "group1")).thenReturn(Optional.empty());
        when(entityHashingService.hashForEntity(pipelineConfig, "group1")).thenReturn("digest");
    }

    @Test
    void shouldAllowToContinueIfTheNewGroupExistAndTheUserIsAnAdminOfTheSame() {
        CruiseConfig cruiseConfig = mock(CruiseConfig.class);
        BasicPipelineConfigs pipelineConfigs = new BasicPipelineConfigs("group1", new Authorization(), pipelineConfig);
        BasicPipelineConfigs pipelineConfigs1 = new BasicPipelineConfigs("group2", new Authorization());
        PipelineGroups pipelineGroups = new PipelineGroups(pipelineConfigs, pipelineConfigs1);

        when(goConfigService.findGroupNameByPipeline(pipelineConfig.name())).thenReturn("group1");
        when(securityService.deniedAdminForGroup(username, "group1")).thenReturn(Optional.empty());
        when(goConfigService.groups()).thenReturn(pipelineGroups);
        when(username.getUsername()).thenReturn(cis("user"));
        when(securityService.deniedAdminForGroup(any(), eq("group2"))).thenReturn(Optional.empty());
        when(cruiseConfig.getPipelineConfigByName(pipelineConfig.name())).thenReturn(pipelineConfig);
        when(entityHashingService.hashForEntity(pipelineConfig, "group1")).thenReturn("digest");

        UpdatePipelineConfigCommand command = new UpdatePipelineConfigCommand(goConfigService, securityService, entityHashingService,
            pipelineConfig, "group2", username, "digest", localizedOperationResult, externalArtifactsService);

        boolean canContinue = command.canContinue(cruiseConfig);

        assertThat(canContinue).isTrue();
    }

    @Test
    void shouldReturnInvalidIfTheOnCancelTaskHasAnError() {
        JobConfig job = new JobConfig(cis("job_name"));
        ExecTask task = new ExecTask("ls", "", "working_dir");
        task.setCancelTask(new ExecTask("", "", ""));
        job.addTask(task);
        PipelineConfig pipeline = PipelineConfigMother.pipelineConfig("P1", new StageConfig(cis("S1"), new JobConfigs(job)));

        UpdatePipelineConfigCommand command = new UpdatePipelineConfigCommand(goConfigService, securityService, null, pipeline, "group", username, "stale_digest", localizedOperationResult, externalArtifactsService);
        BasicCruiseConfig preprocessedConfig = GoConfigMother.defaultCruiseConfig();
        preprocessedConfig.addPipelineWithoutValidation("group", pipeline);

        when(goConfigService.findGroupNameByPipeline(cis("P1"))).thenReturn("group");

        boolean isValid = command.isValid(preprocessedConfig);

        assertThat(isValid).isFalse();
        Task firstTask = preprocessedConfig.pipelineConfigByName(cis("P1")).getFirstStageConfig().getJobs().getFirst().getTasks().getFirst();
        assertThat(firstTask.cancelTask().errors().size()).isEqualTo(1);
        assertThat(firstTask.cancelTask().errors().firstErrorOn(ExecTask.COMMAND)).isEqualTo("Command cannot be empty");
    }
}
