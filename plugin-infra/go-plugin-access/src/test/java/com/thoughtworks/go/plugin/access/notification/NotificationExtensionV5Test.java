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
package com.thoughtworks.go.plugin.access.notification;

import com.thoughtworks.go.domain.JobResult;
import com.thoughtworks.go.domain.JobState;
import com.thoughtworks.go.domain.notificationdata.JobNotificationData;
import com.thoughtworks.go.plugin.access.ExtensionsRegistry;
import com.thoughtworks.go.plugin.api.request.GoPluginApiRequest;
import com.thoughtworks.go.plugin.api.response.DefaultGoPluginApiResponse;
import com.thoughtworks.go.plugin.infra.PluginManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.time.Instant;

import static com.thoughtworks.go.plugin.domain.common.PluginConstants.NOTIFICATION_EXTENSION;
import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class NotificationExtensionV5Test {
    private final PluginManager manager = mock(PluginManager.class);
    private final NotificationExtension extension = new NotificationExtension(manager, mock(ExtensionsRegistry.class));
    private final ArgumentCaptor<GoPluginApiRequest> request = ArgumentCaptor.forClass(GoPluginApiRequest.class);

    private void pluginResponds(String version, String response) {
        when(manager.resolveExtensionVersion("plugin", NOTIFICATION_EXTENSION, NotificationExtension.goSupportedVersions)).thenReturn(version);
        when(manager.isPluginOfType(NOTIFICATION_EXTENSION, "plugin")).thenReturn(true);
        when(manager.submitTo(eq("plugin"), eq(NOTIFICATION_EXTENSION), request.capture())).thenReturn(DefaultGoPluginApiResponse.success(response));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.0", "2.0", "3.0", "4.0"})
    void shouldIgnoreJobInterestForOlderVersions(String version) {
        pluginResponds(version, """
            {"notifications":["stage-status","job-status"]}
            """);

        assertThat(extension.getNotificationsOfInterestFor("plugin")).containsExactly("stage-status");
    }

    @Test
    void shouldAllowJobInterestAlongsideExistingNotifications() {
        pluginResponds("5.0", """
            {"notifications":["stage-status","agent-status","job-status"]}
            """);

        assertThat(extension.getNotificationsOfInterestFor("plugin")).containsExactly("stage-status", "agent-status", "job-status");
    }

    @Test
    void shouldSendJobStatusWithRunIdentifiersAndTransitionTime() {
        pluginResponds("5.0", """
            {"status":"success"}
            """);
        var data = new JobNotificationData("app", 42, "v42", "apps", "build", "2", 123, "test",
            JobState.Scheduled, JobResult.Unknown, null, 456, Instant.parse("2026-01-02T03:04:05Z"));

        assertThat(extension.notify("plugin", "job-status", data).isSuccessful()).isTrue();

        assertThat(request.getValue().extensionVersion()).isEqualTo("5.0");
        assertThat(request.getValue().requestName()).isEqualTo("job-status");
        assertThatJson(request.getValue().requestBody()).isEqualTo("""
            {
              "pipeline": {"name":"app","counter":"42","label":"v42","group":"apps"},
              "stage": {"name":"build","counter":"2"},
              "job": {"id":123,"name":"test","state":"Scheduled","result":"Unknown",
                      "agent-uuid":null,"transition-id":456,"transition-time":"2026-01-02T03:04:05.000+0000"}
            }
            """);
    }
}
