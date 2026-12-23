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
package com.thoughtworks.go.plugin.access.notification.v5;

import com.google.gson.annotations.Expose;
import com.google.gson.annotations.SerializedName;
import com.thoughtworks.go.domain.notificationdata.JobNotificationData;
import com.thoughtworks.go.plugin.access.notification.DataConverter;
import com.thoughtworks.go.util.Dates;

class JobConverter extends DataConverter<JobConverter.JobNotificationDTO> {
    private final JobNotificationData data;

    JobConverter(JobNotificationData data) {
        this.data = data;
    }

    @Override
    protected JobNotificationDTO transformData() {
        return new JobNotificationDTO(
            new Pipeline(data.pipelineName(), data.pipelineCounter(), data.pipelineLabel(), data.pipelineGroup()),
            new Stage(data.stageName(), data.stageCounter()),
            new Job(data.jobId(), data.jobName(), data.state().name(), data.result().name(), data.agentUuid(),
                data.transitionTime() == null ? null : Dates.formatIso8601UtcCompactOffsetWithMillis(data.transitionTime()))
        );
    }

    record JobNotificationDTO(@Expose Pipeline pipeline, @Expose Stage stage, @Expose Job job) {}

    private record Pipeline(@Expose String name, @Expose int counter, @Expose String label, @Expose String group) {}

    private record Stage(@Expose String name, @Expose String counter) {}

    private record Job(@Expose long id, @Expose String name, @Expose String state, @Expose String result,
                       @Expose @SerializedName("agent_uuid") String agentUuid,
                       @Expose @SerializedName("transition_time") String transitionTime) {}
}
