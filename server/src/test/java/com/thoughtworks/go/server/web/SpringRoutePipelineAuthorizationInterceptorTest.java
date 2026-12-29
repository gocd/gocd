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
package com.thoughtworks.go.server.web;

import com.thoughtworks.go.ClearSingleton;
import com.thoughtworks.go.domain.JobIdentifier;
import com.thoughtworks.go.server.security.IsolatedArtifactsAuthority;
import com.thoughtworks.go.server.security.SessionAuthority;
import com.thoughtworks.go.server.service.SecurityService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.stream.Stream;

import static com.thoughtworks.go.server.domain.Username.ANONYMOUS;
import static com.thoughtworks.go.server.newsecurity.SessionUtilsHelper.loginAs;
import static com.thoughtworks.go.server.newsecurity.SessionUtilsHelper.loginAsAnonymous;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

public class SpringRoutePipelineAuthorizationInterceptorTest {

    private SpringRoutePipelineAuthorizationInterceptor permissionInterceptor;
    private SecurityService securityService;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    public void setup() {
        securityService = mock(SecurityService.class);
        permissionInterceptor = new SpringRoutePipelineAuthorizationInterceptor(securityService);
        request = new MockHttpServletRequest();
        request.setParameter("filePath", "report/index.html");
        response = new MockHttpServletResponse();
        loginAsAnonymous(request);
    }

    @AfterEach
    public void tearDown() {
        ClearSingleton.clearSingletons();
    }

    @Test
    public void shouldCheckViewPermissionForGetRequestIfPipelineNamePresent() throws Exception {
        request.setParameter("pipelineName", "cruise");
        request.setMethod("get");
        assumeUserHasViewPermission();
        assertThat(permissionInterceptor.preHandle(request, response, null)).isEqualTo(true);
    }

    @Test
    public void shouldNotCheckViewPermissionIfPipelineNameNotPresent() throws Exception {
        assertThat(permissionInterceptor.preHandle(request, response, null)).isEqualTo(true);
    }

    @Test
    public void shouldCheckOperatePermissionForPostRequest() throws Exception {
        request.setParameter("pipelineName", "cruise");
        request.setMethod("post");
        assumeUserHasOperatePermissionForPipeline();
        assertThat(permissionInterceptor.preHandle(request, response, null)).isTrue();
    }

    @Test
    public void shouldCheckOperatePermissionForStageOperationRequest() throws Exception {
        request.setParameter("pipelineName", "cruise");
        request.setParameter("stageName", "dev");
        request.setMethod("post");
        assumeUserHasOperatePermissionForStage();
        assertThat(permissionInterceptor.preHandle(request, response, null)).isTrue();
    }

    @Test
    public void shouldCheckOperatePermissionForPutRequest() throws Exception {
        request.setParameter("pipelineName", "cruise");
        request.setMethod("put");
        assumeUserHasOperatePermissionForPipeline();
        assertThat(permissionInterceptor.preHandle(request, response, null)).isTrue();
    }

    @Test
    public void shouldNotCheckPermissionsForAgents() throws Exception {
        loginAs(request, "_go_agent_uuid", SessionAuthority.ROLE_AGENT);
        request.setParameter("pipelineName", "cruise");
        request.setMethod("post");
        assertThat(permissionInterceptor.preHandle(request, response, null)).isTrue();
        verifyNoInteractions(securityService);
    }

    @Test
    public void shouldCheckPermissionsForUsersNamedLikeAgents() throws Exception {
        loginAs(request, "_go_agent_uuid", SessionAuthority.ROLE_USER);
        request.setParameter("pipelineName", "cruise");
        request.setMethod("get");
        assertThat(permissionInterceptor.preHandle(request, response, null)).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
    }

    private static final RequestedJob OWN_JOB = new RequestedJob("cruise", "1", "dev stage", "2", "job");

    record RequestedJob(String pipelineName, String pipelineCounter, String stageName, String stageCounter, String buildName) {
        void addTo(MockHttpServletRequest request) {
            request.setParameter("pipelineName", pipelineName);
            request.setParameter("pipelineCounter", pipelineCounter);
            request.setParameter("stageName", stageName);
            request.setParameter("stageCounter", stageCounter);
            request.setParameter("buildName", buildName);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void shouldAllowIsolatedArtifactsToAccessTheirOwnJobIfUserCanViewPipeline(boolean canViewPipeline) throws Exception {
        assertThat(isAllowedForIsolatedArtifacts(OWN_JOB, canViewPipeline)).isEqualTo(canViewPipeline);
    }

    @ParameterizedTest
    @MethodSource("otherJobs")
    public void shouldNotAllowIsolatedArtifactsToAccessOtherJobs(RequestedJob job) throws Exception {
        assertThat(isAllowedForIsolatedArtifacts(job, true)).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
    }

    static Stream<RequestedJob> otherJobs() {
        return Stream.of(
            new RequestedJob("other", "1", "dev stage", "2", "job"),
            new RequestedJob("cruise", "2", "dev stage", "2", "job"),
            new RequestedJob("cruise", "latest", "dev stage", "2", "job"),
            new RequestedJob("cruise", "1", "other", "2", "job"),
            new RequestedJob("cruise", "1", "dev stage", "1", "job"),
            new RequestedJob("cruise", "1", "dev stage", "2", "other"),
            new RequestedJob(null, "1", "dev stage", "2", "job"),
            new RequestedJob("cruise", null, "dev stage", "2", "job"),
            new RequestedJob("cruise", "1", null, "2", "job"),
            new RequestedJob("cruise", "1", "dev stage", null, "job"),
            new RequestedJob("cruise", "1", "dev stage", "2", null)
        );
    }

    @ParameterizedTest
    @ValueSource(strings = {"report/index.html", "index.html", "report.zip", "report.json", "report/cruise-output/index.html"})
    public void shouldAllowIsolatedArtifactsToAccessThosePublishedByJob(String filePath) throws Exception {
        request.setParameter("filePath", filePath);
        assertThat(isAllowedForIsolatedArtifacts(OWN_JOB, true)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "cruise-output/console.log", "CRUISE-OUTPUT/CONSOLE.LOG", "cruise-output", "cruise-output.zip",
        "pluggable-artifact-metadata/docker.json", "", ".zip", ".json"
    })
    public void shouldNotAllowIsolatedArtifactsToAccessFilesManagedByGoCDOrEntireJob(String filePath) throws Exception {
        request.setParameter("filePath", filePath);
        assertThat(isAllowedForIsolatedArtifacts(OWN_JOB, true)).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
    }

    private boolean isAllowedForIsolatedArtifacts(RequestedJob job, boolean canViewPipeline) throws Exception {
        loginAs(request, "bob", new IsolatedArtifactsAuthority(new JobIdentifier("cruise", 1, "1", "dev stage", "2", "job")));
        job.addTo(request);
        request.setMethod("get");
        when(securityService.hasViewPermissionForPipeline(any(), any())).thenReturn(canViewPipeline);
        return permissionInterceptor.preHandle(request, response, null);
    }

    private void assumeUserHasViewPermission() {
        when(securityService.hasViewPermissionForPipeline(ANONYMOUS, "cruise")).thenReturn(true);
    }

    private void assumeUserHasOperatePermissionForPipeline() {
        when(securityService.hasOperatePermissionForPipeline(ANONYMOUS, "cruise")).thenReturn(true);
    }

    private void assumeUserHasOperatePermissionForStage() {
        when(securityService.hasOperatePermissionForStage(ANONYMOUS, "cruise", "dev")).thenReturn(true);
    }
}
