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
package com.thoughtworks.go.server.messaging.notifications;

import com.thoughtworks.go.config.Approval;
import com.thoughtworks.go.config.StageConfig;
import com.thoughtworks.go.domain.AgentInstance;
import com.thoughtworks.go.domain.JobIdentifier;
import com.thoughtworks.go.domain.Stage;
import com.thoughtworks.go.domain.StageIdentifier;
import com.thoughtworks.go.domain.buildcause.BuildCause;
import com.thoughtworks.go.domain.notificationdata.AgentNotificationData;
import com.thoughtworks.go.domain.notificationdata.JobNotificationData;
import com.thoughtworks.go.domain.notificationdata.StageNotificationData;
import com.thoughtworks.go.plugin.access.notification.NotificationExtension;
import com.thoughtworks.go.plugin.access.notification.NotificationPluginRegistry;
import com.thoughtworks.go.server.dao.PipelineDao;
import com.thoughtworks.go.server.dao.StageDao;
import com.thoughtworks.go.server.domain.JobStateTransitionListener;
import com.thoughtworks.go.server.service.GoConfigService;
import com.thoughtworks.go.util.SystemEnvironment;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.io.Serializable;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static com.thoughtworks.go.config.CaseInsensitiveString.cis;
import static com.thoughtworks.go.util.SystemEnvironment.NOTIFICATION_PLUGIN_MESSAGES_TTL_IN_MILLIS;

@Component
public class PluginNotificationService implements JobStateTransitionListener {
    private final NotificationPluginRegistry notificationPluginRegistry;
    private final PluginNotificationsQueueHandler pluginNotificationsQueueHandler;
    private final GoConfigService goConfigService;
    private final PipelineDao pipelineSqlMapDao;
    private final StageDao stageDao;
    private final SystemEnvironment systemEnvironment;
    private final Map<String, NotificationDataCreator<?, ? extends Serializable>> notificationCreators = new HashMap<>();

    @Autowired
    public PluginNotificationService(NotificationPluginRegistry notificationPluginRegistry,
                                     PluginNotificationsQueueHandler pluginNotificationsQueueHandler,
                                     GoConfigService goConfigService,
                                     PipelineDao pipelineSqlMapDao, StageDao stageDao, SystemEnvironment systemEnvironment) {
        this.notificationPluginRegistry = notificationPluginRegistry;
        this.pluginNotificationsQueueHandler = pluginNotificationsQueueHandler;
        this.goConfigService = goConfigService;
        this.pipelineSqlMapDao = pipelineSqlMapDao;
        this.stageDao = stageDao;
        this.systemEnvironment = systemEnvironment;
        notificationCreators.put(NotificationExtension.STAGE_STATUS_CHANGE_NOTIFICATION, new StageNotificationDataCreator());
        notificationCreators.put(NotificationExtension.AGENT_STATUS_CHANGE_NOTIFICATION, new AgentNotificationDataCreator());
        notificationCreators.put(NotificationExtension.JOB_STATUS_CHANGE_NOTIFICATION, new JobNotificationDataCreator());
    }

    @Override
    public boolean isInterestedInJobTransitions() {
        return notificationPluginRegistry.isAnyPluginInterestedIn(NotificationExtension.JOB_STATUS_CHANGE_NOTIFICATION);
    }

    @Override
    public void jobStateChanged(Transition transition) {
        notify(NotificationExtension.JOB_STATUS_CHANGE_NOTIFICATION, transition);
    }

    public void notifyAgentStatus(AgentInstance agentInstance) {
        notify(NotificationExtension.AGENT_STATUS_CHANGE_NOTIFICATION, agentInstance);
    }

    public void notifyStageStatus(Stage stage) {
        notify(NotificationExtension.STAGE_STATUS_CHANGE_NOTIFICATION, stage);
    }

    private void notify(String requestName, Object instance) {
        Set<String> interestedPlugins = notificationPluginRegistry.getPluginsInterestedIn(requestName);
        if (interestedPlugins.isEmpty()) {
            return;
        }
        long timeToLive = systemEnvironment.get(NOTIFICATION_PLUGIN_MESSAGES_TTL_IN_MILLIS);
        @SuppressWarnings("unchecked") var creator = (NotificationDataCreator<Object, ? extends Serializable>) notificationCreators.get(requestName);
        var data = creator.notificationDataFor(instance);
        for (String pluginId : interestedPlugins) {
            PluginNotificationMessage<?> message = new PluginNotificationMessage<>(pluginId, requestName, data);
            pluginNotificationsQueueHandler.post(message, timeToLive);
        }
    }

    private class JobNotificationDataCreator implements NotificationDataCreator<Transition, JobNotificationData> {
        @Override
        public JobNotificationData notificationDataFor(Transition transition) {
            JobIdentifier id = transition.identifier();
            String group = goConfigService.findGroupNameByPipelineOptional(cis(id.getPipelineName())).orElse(null);
            return new JobNotificationData(id.getPipelineName(), id.getPipelineCounter(), id.getPipelineLabel(), group,
                id.getStageName(), id.getStageCounter(), id.getBuildId(), id.getBuildName(), transition.state(), transition.result(),
                transition.agentUuid(), transition.transitionId(), transition.time());
        }
    }

    private static class AgentNotificationDataCreator implements NotificationDataCreator<AgentInstance, AgentNotificationData> {
        @Override
        public AgentNotificationData notificationDataFor(AgentInstance agentInstance) {
            return new AgentNotificationData(agentInstance.getUuid(),
                    agentInstance.getHostname(),
                    agentInstance.isElastic(),
                    agentInstance.getIpAddress(),
                    agentInstance.getOperatingSystem(),
                    agentInstance.freeDiskSpace().toString(),
                    agentInstance.getAgentConfigStatus().name(),
                    agentInstance.getRuntimeStatus().agentState().name(),
                    agentInstance.getRuntimeStatus().buildState().name(),
                    Instant.now()
            );
        }
    }

    private class StageNotificationDataCreator implements NotificationDataCreator<Stage, StageNotificationData> {
        @Override
        public StageNotificationData notificationDataFor(Stage stage) {
            String pipelineName = stage.getIdentifier().getPipelineName();
            String pipelineGroup = goConfigService.findGroupNameByPipelineOptional(cis(pipelineName)).orElse(null);
            BuildCause buildCause = pipelineSqlMapDao.findBuildCauseOfPipelineByNameAndCounter(pipelineName, stage.getIdentifier().getPipelineCounter());

            if (!goConfigService.isFirstStage(pipelineName, stage.getName())) {
                stage.setPreviousStage(previousStage(stage));
            }

            return new StageNotificationData(stage, buildCause, pipelineGroup);
        }
    }

    private StageIdentifier previousStage(Stage stage) {
        StageIdentifier previousStageIdentifier = null;
        StageIdentifier currentStageIdentifier = stage.getIdentifier();
        String pipelineName = currentStageIdentifier.getPipelineName();

        if (isStageAutomaticallyTriggered(stage) || (isManualStage(stage) && !isStageReRun(stage))) {
            StageConfig previousStage = goConfigService.previousStage(pipelineName, stage.getName());
            int latestCounter = stageDao.findLatestStageCounter(stage.getIdentifier().pipelineIdentifier(), previousStage.name().toString());
            previousStageIdentifier = new StageIdentifier(currentStageIdentifier.pipelineIdentifier(), previousStage.name().toString(), Integer.toString(latestCounter));
        }

        return previousStageIdentifier;
    }

    private boolean isStageReRun(Stage stage) {
        return stage.getCounter() > 1;
    }

    private boolean isStageAutomaticallyTriggered(Stage stage) {
        return BuildCause.APPROVER_AUTOMATICALLY_TRIGGERED.equalsIgnoreCase(stage.getApprovedBy());
    }

    private boolean isManualStage(Stage stage) {
        return Approval.TYPE_MANUAL.equalsIgnoreCase(stage.getApprovalType());
    }

    private interface NotificationDataCreator<T, V extends Serializable> {
        V notificationDataFor(T t);
    }
}
