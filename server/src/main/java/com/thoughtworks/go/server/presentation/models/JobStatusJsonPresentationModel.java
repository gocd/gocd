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
package com.thoughtworks.go.server.presentation.models;

import com.thoughtworks.go.config.Agent;
import com.thoughtworks.go.domain.JobInstance;
import com.thoughtworks.go.domain.JobResult;
import com.thoughtworks.go.domain.JobState;
import com.thoughtworks.go.domain.NullAgent;
import com.thoughtworks.go.server.web.JsonView;

import java.time.Duration;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;

import static com.thoughtworks.go.domain.JobState.*;
import static java.lang.String.valueOf;

public class JobStatusJsonPresentationModel {
    private final Agent agent;
    private final JobInstance instance;
    private final Duration lastCompletedDuration;

    public JobStatusJsonPresentationModel(JobInstance instance, Agent agent) {
        this(instance, agent, Duration.ZERO);
    }

    public JobStatusJsonPresentationModel(JobInstance instance, Agent agent, Duration lastCompletedDuration) {
        this.instance = instance;

        if (null == instance.getAgentUuid()) {
            agent = NullAgent.createNullAgent();
        }

        if (null == agent) {
            agent = Agent.blankAgent(instance.getAgentUuid());
        }

        this.agent = agent;
        this.lastCompletedDuration = lastCompletedDuration;
    }

    public JobStatusJsonPresentationModel(JobInstance instance) {
        this(instance, null);
    }

    public Map<String, Object> toJsonHash() {
        Map<String, Object> jsonParams = new LinkedHashMap<>();
        jsonParams.put("agent", agent.getHostnameForDisplay());
        jsonParams.put("agent_ip", agent.getIpaddress());
        jsonParams.put("agent_uuid", agent.getUuid());
        jsonParams.put("build_scheduled_date", getScheduledTime());
        jsonParams.put("build_assigned_date", getPreciseDateFor(Assigned));
        jsonParams.put("build_preparing_date", getPreciseDateFor(Preparing));
        jsonParams.put("build_building_date", getPreciseDateFor(Building));
        jsonParams.put("build_completing_date", getPreciseDateFor(Completing));
        jsonParams.put("build_completed_date", getPreciseDateFor(Completed));
        jsonParams.put("current_status", instance.displayStatusWithResult());
        jsonParams.put("current_build_duration", String.valueOf(instance.getElapsedTime().toSeconds()));
        jsonParams.put("last_build_duration", String.valueOf(lastCompletedDuration.toSeconds()));
        jsonParams.put("id", Long.toString(getBuildInstanceId()));
        jsonParams.put("is_completed", valueOf(instance.isCompleted()));
        jsonParams.put("name", getName());
        jsonParams.put("result", getResult().toString());
        jsonParams.put("buildLocator", instance.buildLocatorUrlSafe());
        jsonParams.put("buildLocatorForDisplay", instance.buildLocatorForDisplay());
        return jsonParams;
    }

    public String toJsonString() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("building_info", this.toJsonHash());
        return new JsonView().renderJson(info);
    }

    public String getName() {
        return instance.getName();
    }

    public long getPipelineId() {
        return instance.getStageId();
    }

    public JobResult getResult() {
        return this.instance.getResult();
    }

    public String getStatus() {
        JobState currentStatus = instance.currentStatus();
        return currentStatus == JobState.Scheduled || currentStatus == JobState.Waiting
                ? getResult().toString() : currentStatus.toString().toLowerCase();
    }

    public long getBuildInstanceId() {
        return instance.getId();
    }

    public String getUrl() {
        return String.valueOf(instance.getId());
    }

    public boolean isSame(long buildInstanceId) {
        return instance.getId() == buildInstanceId;
    }

    public String getBuildLocatorUrlSafe() {
        return instance.buildLocatorUrlSafe();
    }

    public String getBuildLocatorForDisplay() {
        return instance.buildLocatorForDisplay();
    }

    private long getPreciseDateFor(JobState state) {
        Date date = instance.getStartedDateFor(state);
        if (date != null) {
            return date.getTime();
        }
        return -1;
    }


    public long getScheduledTime() {
        Date date = instance.getScheduledDate();
        if (date != null) {
            return date.getTime();
        }
        return -1;
    }

    public boolean isCopy() {
        return instance.isCopy();
    }
}
