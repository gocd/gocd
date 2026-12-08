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

import com.thoughtworks.go.config.Agent;
import com.thoughtworks.go.config.Tabs;
import com.thoughtworks.go.config.TrackingTool;
import com.thoughtworks.go.config.elastic.ClusterProfile;
import com.thoughtworks.go.config.exceptions.BadRequestException;
import com.thoughtworks.go.config.exceptions.HttpException;
import com.thoughtworks.go.config.exceptions.RecordNotFoundException;
import com.thoughtworks.go.config.policy.SupportedAction;
import com.thoughtworks.go.config.policy.SupportedEntity;
import com.thoughtworks.go.domain.*;
import com.thoughtworks.go.plugin.access.elastic.ElasticAgentMetadataStore;
import com.thoughtworks.go.plugin.domain.elastic.ElasticAgentPluginInfo;
import com.thoughtworks.go.server.dao.JobAgentMetadataDao;
import com.thoughtworks.go.server.dao.JobInstanceDao;
import com.thoughtworks.go.server.newsecurity.utils.SessionUtils;
import com.thoughtworks.go.server.presentation.models.JobDetailPresentationModel;
import com.thoughtworks.go.server.presentation.models.JobStatusJsonPresentationModel;
import com.thoughtworks.go.server.service.*;
import com.thoughtworks.go.server.service.support.toggle.Toggles;
import com.thoughtworks.go.server.util.ErrorHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.ModelAndView;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.*;

import static com.thoughtworks.go.config.CaseInsensitiveString.cis;
import static com.thoughtworks.go.i18n.LocalizedMessage.resourceNotFound;
import static com.thoughtworks.go.server.controller.ExceptionsPage.ERROR_MESSAGE_KEY;
import static com.thoughtworks.go.server.controller.actions.JsonAction.jsonFound;
import static com.thoughtworks.go.server.controller.actions.JsonAction.jsonNotFound;
import static com.thoughtworks.go.util.json.JsonAware.ERROR_KEY;
import static org.apache.commons.lang3.StringUtils.isNumeric;

/*
 * Handles requests for Build Details: See urlrewrite.xml.
 */
@Controller
public class JobController {

    private static final Logger LOGGER = LoggerFactory.getLogger(JobController.class);
    private static final String BUILD_DETAIL_PAGE_VIEW_NAME = "build_detail/build_detail_page";

    private JobInstanceService jobInstanceService;
    private AgentService agentService;
    private JobInstanceDao jobInstanceDao;
    private GoConfigService goConfigService;
    private PipelineService pipelineService;
    private RestfulService restfulService;
    private ArtifactsService artifactService;
    private StageService stageService;
    private JobAgentMetadataDao jobAgentMetadataDao;
    private SecurityService securityService;

    private final ElasticAgentMetadataStore elasticAgentMetadataStore = ElasticAgentMetadataStore.instance();

    public JobController() {
    }

    @Autowired
    public JobController(
        JobInstanceService jobInstanceService, AgentService agentService, JobInstanceDao jobInstanceDao,
        GoConfigService goConfigService, PipelineService pipelineService, RestfulService restfulService,
        ArtifactsService artifactService, StageService stageService,
        JobAgentMetadataDao jobAgentMetadataDao, SecurityService securityService) {
        this.jobInstanceService = jobInstanceService;
        this.agentService = agentService;
        this.jobInstanceDao = jobInstanceDao;
        this.goConfigService = goConfigService;
        this.pipelineService = pipelineService;
        this.restfulService = restfulService;
        this.artifactService = artifactService;
        this.stageService = stageService;
        this.jobAgentMetadataDao = jobAgentMetadataDao;
        this.securityService = securityService;
    }

    @RequestMapping(value = "/tab/build/recent", method = RequestMethod.GET)
    public ModelAndView jobDetail(@RequestParam("pipelineName") String pipelineName,
                                  @RequestParam("pipelineCounter") String pipelineCounter,
                                  @RequestParam("stageName") String stageName,
                                  @RequestParam("stageCounter") String stageCounter,
                                  @RequestParam("jobName") String jobName) {
        OptionalInt pipelineCounterValue = pipelineService.resolvePipelineCounter(pipelineName, pipelineCounter);

        if (pipelineCounterValue.isEmpty()) {
            throw new BadRequestException(String.format("Expected numeric pipelineCounter or latest keyword, but received '%s' for [%s/%s/%s/%s/%s]", pipelineCounter, pipelineName, pipelineCounter, stageName,
                    stageCounter, jobName));
        }

        if (!isValidCounter(stageCounter)) {
            throw new BadRequestException(String.format("Expected numeric stageCounter or latest keyword, but received '%s' for [%s/%s/%s/%s/%s]", stageCounter, pipelineName, pipelineCounter, stageName,
                    stageCounter, jobName));

        }

        Pipeline pipeline = pipelineService.findPipelineByNameAndCounter(pipelineName, pipelineCounterValue.getAsInt());

        if (pipeline == null) {
            throw jobNotFound(pipelineName, pipelineCounter, stageName, stageCounter, jobName);
        }

        StageIdentifier stageIdentifier = restfulService.translateStageCounter(pipeline.getIdentifier(), stageName, stageCounter);

        JobInstance instance = jobInstanceDao.mostRecentJobWithTransitions(new JobIdentifier(stageIdentifier, jobName));
        if (instance.isNull()) {
            throw jobNotFound(pipelineName, pipelineCounter, stageName, stageCounter, jobName);
        }
        return getModelAndView(instance);
    }

    private static RecordNotFoundException jobNotFound(String pipelineName, String pipelineCounter, String stageName, String stageCounter, String jobName) {
        return new RecordNotFoundException(String.format("Job %s/%s/%s/%s/%s not found", pipelineName, pipelineCounter, stageName, stageCounter, jobName));
    }

    @ErrorHandler
    public ModelAndView handleError(HttpServletRequest request, HttpServletResponse response, Exception e) {
        if (e instanceof HttpException httpException) {
            LOGGER.warn("Job detail page error: {}", e.getMessage());
            response.setStatus(httpException.getStatus().value());
        } else {
            LOGGER.error("Job detail page error: ", e);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return new ModelAndView(ExceptionsPage.VIEW_NAME, Map.of(ERROR_MESSAGE_KEY, e.getMessage()));
    }

    @RequestMapping(value = "/**/jobStatus.json", method = RequestMethod.GET)
    public ModelAndView handleRequest(@RequestParam(value = "pipelineName") String pipelineName,
                                      @RequestParam(value = "stageName") String stageName,
                                      @RequestParam(value = "jobId") long jobId,
                                      HttpServletResponse response) {
        Object json;
        try {
            JobInstance requestedInstance = jobInstanceService.buildByIdWithTransitions(jobId);

            if (!requestedInstance.getPipelineName().equalsIgnoreCase(pipelineName) ||
                !requestedInstance.getStageName().equalsIgnoreCase(stageName)) {
                return jsonNotFound(Map.of(ERROR_KEY, resourceNotFound("jobId", String.valueOf(jobId)))).respond(response);
            }

            JobInstance mostRecentJobInstance = jobInstanceDao.mostRecentJobWithTransitions(requestedInstance.getIdentifier());

            JobStatusJsonPresentationModel presenter = new JobStatusJsonPresentationModel(mostRecentJobInstance,
                    agentService.findAgentByUUID(mostRecentJobInstance.getAgentUuid()),
                    stageService.getBuildDuration(mostRecentJobInstance));
            json = createBuildInfo(presenter);
        } catch (Exception e) {
            LOGGER.warn("Unexpected error rendering job status as JSON", e);
            json = Map.of(ERROR_KEY, e.getMessage());
        }
        return jsonFound(json).respond(response);
    }

    private JobDetailPresentationModel presenter(JobInstance current) {
        String pipelineName = current.getIdentifier().getPipelineName();
        String stageName = current.getIdentifier().getStageName();
        JobInstances recent25 = jobInstanceService.latestCompletedJobs(pipelineName, stageName, current.getName());
        Pipeline pipelineWithOneBuild = pipelineService.wrapBuildDetails(current);
        Tabs customizedTabs = goConfigService.getCustomizedTabs(pipelineWithOneBuild.getName(),
                pipelineWithOneBuild.getFirstStage().getName(), current.getName());
        TrackingTool trackingTool = goConfigService.pipelineConfigNamed(
                cis(pipelineWithOneBuild.getName())).trackingToolOrDefault();
        Stage stage = stageService.getStageByBuild(current);
        return new JobDetailPresentationModel(current, recent25, pipelineWithOneBuild, customizedTabs, trackingTool, artifactService, stage);
    }

    private boolean isValidCounter(String pipelineCounter) {
        return isNumeric(pipelineCounter) || JobIdentifier.LATEST.equalsIgnoreCase(pipelineCounter);
    }

    private ModelAndView getModelAndView(JobInstance jobDetail) {
        final JobDetailPresentationModel presenter = presenter(jobDetail);
        Map<String, Object> data = new HashMap<>();
        data.put("presenter", presenter);
        data.put("websocketEnabled", Toggles.isToggleOn(Toggles.BROWSER_CONSOLE_LOG_WS));
        data.put("isEditableViaUI", goConfigService.isPipelineEditable(jobDetail.getPipelineName()));
        data.put("isAgentAlive", agentService.isRegistered(jobDetail.getAgentUuid()));
        addElasticAgentInfo(jobDetail, data);
        return new ModelAndView(BUILD_DETAIL_PAGE_VIEW_NAME, data);
    }

    private void addElasticAgentInfo(JobInstance jobInstance, Map<String, Object> data) {
        if (!jobInstance.currentStatus().isActive()) {
            return;
        }

        final JobAgentMetadata jobAgentMetadata = jobAgentMetadataDao.load(jobInstance.getId());
        if (jobAgentMetadata == null) {
            return;
        }

        ClusterProfile clusterProfile = jobAgentMetadata.clusterProfile();
        if (clusterProfile == null) {
            return;
        }

        final String pluginId = clusterProfile.getPluginId();
        final ElasticAgentPluginInfo pluginInfo = elasticAgentMetadataStore.getPluginInfo(pluginId);

        if (pluginInfo != null && pluginInfo.getCapabilities().supportsAgentStatusReport()) {
            String clusterProfileId = jobAgentMetadata.clusterProfile().getId();
            String elasticProfileId = jobAgentMetadata.elasticProfile().getId();
            data.put("clusterProfileId", clusterProfileId);
            data.put("elasticAgentProfileId", elasticProfileId);
            data.put("elasticAgentPluginId", pluginId);
            data.put("doesUserHaveViewAccessToStatusReportPage", securityService.doesUserHasPermissions(SessionUtils.currentUsername(), SupportedAction.VIEW, SupportedEntity.ELASTIC_AGENT_PROFILE, elasticProfileId, clusterProfileId));

            final Agent agent = agentService.getAgentByUUID(jobInstance.getAgentUuid());

            if (agent != null && agent.isElastic()) {
                data.put("elasticAgentPluginId", agent.getElasticPluginId());
                data.put("elasticAgentId", agent.getElasticAgentId());
            }
        }
    }

    private List<Map<String, Object>> createBuildInfo(JobStatusJsonPresentationModel presenter) {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("building_info", presenter.toJsonHash());
        List<Map<String, Object>> jsonList = new ArrayList<>();
        jsonList.add(info);
        return jsonList;
    }
}
