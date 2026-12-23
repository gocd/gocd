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
package com.thoughtworks.go.domain.notificationdata;

import com.thoughtworks.go.domain.JobResult;
import com.thoughtworks.go.domain.JobState;

import java.io.Serializable;
import java.time.Instant;

public record JobNotificationData(
    String pipelineName,
    int pipelineCounter,
    String pipelineLabel,
    String pipelineGroup,
    String stageName,
    String stageCounter,
    long jobId,
    String jobName,
    JobState state,
    JobResult result,
    String agentUuid,
    long transitionId,
    Instant transitionTime
) implements Serializable {}
