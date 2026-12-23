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

import com.thoughtworks.go.domain.notificationdata.JobNotificationData;
import com.thoughtworks.go.plugin.access.notification.v4.JsonMessageHandler4_0;

public class JsonMessageHandler5_0 extends JsonMessageHandler4_0 {
    @Override
    public boolean supportsJobStatus() {
        return true;
    }

    @Override
    public <T> String requestMessageForNotify(T data) {
        if (data instanceof JobNotificationData job) {
            return new JobConverter(job).createRequest();
        }
        return super.requestMessageForNotify(data);
    }
}
