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
package com.thoughtworks.go.server.controller;

import com.thoughtworks.go.ClearSingleton;
import com.thoughtworks.go.config.Agent;
import com.thoughtworks.go.config.GoConfigDao;
import com.thoughtworks.go.config.elastic.ClusterProfile;
import com.thoughtworks.go.config.elastic.ElasticProfile;
import com.thoughtworks.go.config.exceptions.RecordNotFoundException;
import com.thoughtworks.go.domain.JobAgentMetadata;
import com.thoughtworks.go.domain.JobInstance;
import com.thoughtworks.go.domain.Pipeline;
import com.thoughtworks.go.domain.Stage;
import com.thoughtworks.go.fixture.PipelineWithTwoStages;
import com.thoughtworks.go.plugin.access.elastic.ElasticAgentMetadataStore;
import com.thoughtworks.go.plugin.domain.elastic.Capabilities;
import com.thoughtworks.go.plugin.domain.elastic.ElasticAgentPluginInfo;
import com.thoughtworks.go.plugin.infra.plugininfo.GoPluginDescriptor;
import com.thoughtworks.go.server.dao.DatabaseAccessHelper;
import com.thoughtworks.go.server.dao.JobAgentMetadataDao;
import com.thoughtworks.go.server.dao.JobInstanceDao;
import com.thoughtworks.go.server.persistence.MaterialRepository;
import com.thoughtworks.go.server.presentation.models.JobDetailPresentationModel;
import com.thoughtworks.go.server.service.*;
import com.thoughtworks.go.server.transaction.TransactionTemplate;
import com.thoughtworks.go.server.util.UuidGenerator;
import com.thoughtworks.go.util.GoConfigFileHelper;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.web.servlet.ModelAndView;

import java.net.HttpURLConnection;
import java.nio.file.Path;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.junit.jupiter.api.Assertions.assertNull;


@ExtendWith(ClearSingleton.class)
@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = {
        "classpath:/applicationContext-global.xml",
        "classpath:/applicationContext-dataLocalAccess.xml",
        "classpath:/testPropertyConfigurer.xml",
        "classpath:/spring-all-servlet.xml",
})
public class JobControllerIntegrationTest {

    private JobController controller;
    private MockHttpServletResponse response;
    private MockHttpServletRequest request;
    @Autowired
    private JobInstanceService jobInstanceService;
    @Autowired
    private JobInstanceDao jobInstanceDao;
    @Autowired
    private GoConfigService goConfigService;
    @Autowired
    private AgentService agentService;
    @Autowired
    private PipelineService pipelineService;
    @Autowired
    private RestfulService restfulService;
    @Autowired
    private ArtifactsService artifactService;
    @Autowired
    private DatabaseAccessHelper dbHelper;
    @Autowired
    private GoConfigDao goConfigDao;
    @Autowired
    private MaterialRepository materialRepository;
    @Autowired
    private StageService stageService;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private JobAgentMetadataDao jobAgentMetadataDao;
    @Autowired
    private UuidGenerator uuidGenerator;
    @Autowired
    private SecurityService securityService;

    private PipelineWithTwoStages pipelineFixture;

    @BeforeEach
    public void setUp(@TempDir Path tempDir) throws Exception {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        pipelineFixture = new PipelineWithTwoStages(materialRepository, transactionTemplate, tempDir);
        pipelineFixture.usingConfigHelper(new GoConfigFileHelper().usingCruiseConfigDao(goConfigDao)).usingDbHelper(dbHelper).onSetUp();
        controller = new JobController(jobInstanceService, agentService, jobInstanceDao,
                goConfigService, pipelineService, restfulService, artifactService, stageService, jobAgentMetadataDao, securityService);
    }

    @AfterEach
    public void tearDown() throws Exception {
        pipelineFixture.onTearDown();
    }

    @Test
    public void shouldSupportPipelineCounter() {
        Pipeline pipeline = pipelineFixture.createdPipelineWithAllStagesPassed();
        Stage stage = pipeline.getFirstStage();
        JobInstance job = stage.getFirstJob();
        ModelAndView modelAndView = controller.jobDetail(pipeline.getName(), String.valueOf(pipeline.getCounter()),
                stage.getName(), String.valueOf(stage.getCounter()), job.getName());
        assertThat(presenter(modelAndView).getBuildLocatorUrlSafe()).isEqualTo(job.getIdentifier().buildLocatorUrlSafe());
    }

    @Test
    public void shouldReturnNotFoundWhenFailedToFindPipelineInstance() {
        assertNotFound(() -> controller.jobDetail(pipelineFixture.pipelineName, "1", pipelineFixture.devStage, "1", "invalid-job"),
            "Job %s/1/%s/1/invalid-job not found".formatted(pipelineFixture.pipelineName, pipelineFixture.devStage));
    }

    @Test
    public void shouldReturnNotFoundWhenFailedToFindJobWithinExistingPipelineInstance() {
        Pipeline pipeline = pipelineFixture.createdPipelineWithAllStagesPassed();
        String counter = String.valueOf(pipeline.getCounter());

        assertNotFound(() -> controller.jobDetail(pipeline.getName(), counter, pipelineFixture.devStage, "1", "invalid-job"),
            "Job %s/%s/%s/1/invalid-job not found".formatted(pipeline.getName(), counter, pipelineFixture.devStage));
        assertNotFound(() -> controller.jobDetail(pipeline.getName(), counter, "invalid-stage", "1", PipelineWithTwoStages.JOB_FOR_DEV_STAGE),
            "Job %s/%s/invalid-stage/1/%s not found".formatted(pipeline.getName(), counter, PipelineWithTwoStages.JOB_FOR_DEV_STAGE));
    }

    private void assertNotFound(ThrowingCallable jobDetail, String expectedMessage) {
        Throwable e = catchThrowable(jobDetail);
        assertThat(e).isInstanceOf(RecordNotFoundException.class).hasMessage(expectedMessage);

        response = new MockHttpServletResponse();
        ModelAndView modelAndView = controller.handleError(request, response, (Exception) e);
        assertThat(response.getStatus()).isEqualTo(HttpURLConnection.HTTP_NOT_FOUND);
        assertThat((String) modelAndView.getModel().get(ExceptionsPage.ERROR_MESSAGE_KEY)).isEqualTo(expectedMessage);
    }

    @Test
    public void shouldFindJobByPipelineCounterEvenMultiplePipelinesHaveSameLabel() {
        pipelineFixture.configLabelTemplateUsingMaterialRevision();
        Pipeline oldPipeline = pipelineFixture.createdPipelineWithAllStagesPassed();
        Stage stage = oldPipeline.getFirstStage();
        JobInstance job = stage.getFirstJob();
        ModelAndView modelAndView = controller.jobDetail(oldPipeline.getName(),
                String.valueOf(oldPipeline.getCounter()),
                stage.getName(), String.valueOf(stage.getCounter()), job.getName());
        assertThat(presenter(modelAndView).getBuildLocatorUrlSafe()).isEqualTo(job.getIdentifier().buildLocatorUrlSafe());
    }

    @Test
    public void shouldCreateJobPresentationModelWithRightStage() {
        controller = new JobController(jobInstanceService, agentService, jobInstanceDao,
                goConfigService, pipelineService, restfulService, artifactService, stageService, jobAgentMetadataDao, securityService);
        pipelineFixture.configLabelTemplateUsingMaterialRevision();
        Pipeline pipeline = pipelineFixture.createdPipelineWithAllStagesPassed();
        Stage devStage = pipeline.getStages().byName("dev");
        JobInstance job = devStage.getFirstJob();

        ModelAndView modelAndView = controller.jobDetail(pipeline.getName(), String.valueOf(pipeline.getCounter()), devStage.getName(), String.valueOf(devStage.getCounter()), job.getName());

        assertThat(presenter(modelAndView).getStageLocatorUrlSafe()).isEqualTo(devStage.stageLocatorUrlSafe());
        assertThat(presenter(modelAndView).getStage()).isEqualTo(devStage);
    }

    @Test
    public void jobDetailModel_shouldHaveTheElasticProfilePluginIdWhenAgentIsNotAssigned() {
        Pipeline pipeline = pipelineFixture.createPipelineWithFirstStageAssigned();
        Stage stage = pipeline.getFirstStage();
        JobInstance job = stage.getFirstJob();
        GoPluginDescriptor.About about = GoPluginDescriptor.About.builder().name("name").version("0.1").targetGoVersion("17.3.0").description("desc").build();
        GoPluginDescriptor descriptor = GoPluginDescriptor.builder().id("plugin_id").about(about).build();
        ElasticAgentMetadataStore.instance().setPluginInfo(new ElasticAgentPluginInfo(descriptor, null, null, null, null, new Capabilities(false, true)));

        ElasticProfile profile = new ElasticProfile("profile_id", "cluster_profile_id", Collections.emptyList());
        ClusterProfile clusterProfile = new ClusterProfile("cluster_profile_id", "plugin_id", Collections.emptyList());

        pipelineFixture.addJobAgentMetadata(new JobAgentMetadata(job.getId(), profile, clusterProfile));

        ModelAndView modelAndView = controller.jobDetail(pipeline.getName(), String.valueOf(pipeline.getCounter()),
                stage.getName(), String.valueOf(stage.getCounter()), job.getName());

        assertThat(modelAndView.getModel().get("elasticAgentPluginId")).isEqualTo("plugin_id");
    }

    @Test
    public void jobDetailModel_shouldHaveTheElasticPluginIdAndElasticAgentIdWhenAgentIsAssigned() {
        Pipeline pipeline = pipelineFixture.createPipelineWithFirstStageAssigned();
        Stage stage = pipeline.getFirstStage();
        JobInstance job = stage.getFirstJob();

        GoPluginDescriptor.About about = GoPluginDescriptor.About.builder().name("name").version("0.1").targetGoVersion("17.3.0").description("desc").build();
        GoPluginDescriptor descriptor = GoPluginDescriptor.builder().id("plugin_id").about(about).build();
        ElasticAgentMetadataStore.instance().setPluginInfo(new ElasticAgentPluginInfo(descriptor, null, null, null, null, new Capabilities(false, true)));

        ElasticProfile profile = new ElasticProfile("profile_id", "cluster_profile_id", Collections.emptyList());
        ClusterProfile clusterProfile = new ClusterProfile("cluster_profile_id", "plugin_id", Collections.emptyList());

        pipelineFixture.addJobAgentMetadata(new JobAgentMetadata(job.getId(), profile, clusterProfile));

        final Agent agent = new Agent(job.getAgentUuid(), "localhost", "127.0.0.1", uuidGenerator.randomUuid());
        agent.setElasticAgentId("elastic_agent_id");
        agent.setElasticPluginId("plugin_id");
        agentService.saveOrUpdate(agent);

        ModelAndView modelAndView = controller.jobDetail(pipeline.getName(), String.valueOf(pipeline.getCounter()),
                stage.getName(), String.valueOf(stage.getCounter()), job.getName());

        assertThat(modelAndView.getModel().get("elasticAgentPluginId")).isEqualTo("plugin_id");
        assertThat(modelAndView.getModel().get("elasticAgentId")).isEqualTo("elastic_agent_id");
    }

    @Test
    public void jobDetailModel_shouldNotHaveTheElasticProfilePluginIdAndElasticAgentIdWhenAgentIsNotElasticAgent() {
        Pipeline pipeline = pipelineFixture.createPipelineWithFirstStageAssigned();
        Stage stage = pipeline.getFirstStage();
        JobInstance job = stage.getFirstJob();

        final Agent agent = new Agent(job.getAgentUuid(), "localhost", "127.0.0.1", uuidGenerator.randomUuid());
        agentService.saveOrUpdate(agent);

        ModelAndView modelAndView = controller.jobDetail(pipeline.getName(), String.valueOf(pipeline.getCounter()),
                stage.getName(), String.valueOf(stage.getCounter()), job.getName());

        assertNull(modelAndView.getModel().get("elasticAgentPluginId"));
        assertNull(modelAndView.getModel().get("elasticAgentId"));
    }

    @Test
    public void jobDetailModel_shouldNotHaveElasticPluginIdAndElasticAgentIdForACompletedJob() {
        Pipeline pipeline = pipelineFixture.createdPipelineWithAllStagesPassed();
        Stage stage = pipeline.getFirstStage();
        JobInstance job = stage.getFirstJob();

        final Agent agent = new Agent(job.getAgentUuid(), "localhost", "127.0.0.1", uuidGenerator.randomUuid());
        agent.setElasticAgentId("elastic_agent_id");
        agent.setElasticPluginId("plugin_id");
        agentService.saveOrUpdate(agent);

        ModelAndView modelAndView = controller.jobDetail(pipeline.getName(), String.valueOf(pipeline.getCounter()),
                stage.getName(), String.valueOf(stage.getCounter()), job.getName());

        assertNull(modelAndView.getModel().get("elasticAgentPluginId"));
        assertNull(modelAndView.getModel().get("elasticAgentId"));
    }

    private JobDetailPresentationModel presenter(ModelAndView modelAndView) {
        return (JobDetailPresentationModel) modelAndView.getModel().get("presenter");
    }
}
