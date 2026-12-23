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

import com.thoughtworks.go.domain.notificationdata.JobNotificationData;
import com.thoughtworks.go.server.messaging.PluginAwareMessage;
import org.jetbrains.annotations.Nullable;

import java.io.Serializable;

public record PluginNotificationMessage<T extends Serializable>(
    String pluginId,
    String requestName,
    T data
) implements PluginAwareMessage {
    // Bound the number of groups so long-running jobs keep their consumer even as new jobs are scheduled.
    private static final int JOB_GROUP_COUNT = 256;

    @Override
    public @Nullable String messageGroupId() {
        return data instanceof JobNotificationData job ? "job-" + job.jobId() % JOB_GROUP_COUNT : null;
    }
}
