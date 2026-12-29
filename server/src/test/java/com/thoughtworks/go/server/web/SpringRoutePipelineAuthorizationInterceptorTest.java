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
import com.thoughtworks.go.server.security.SessionAuthority;
import com.thoughtworks.go.server.service.SecurityService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static com.thoughtworks.go.server.domain.Username.ANONYMOUS;
import static com.thoughtworks.go.server.newsecurity.SessionUtilsHelper.loginAs;
import static com.thoughtworks.go.server.newsecurity.SessionUtilsHelper.loginAsAnonymous;
import static org.assertj.core.api.Assertions.assertThat;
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
        loginAs(request, "_go_agent_uuid", SessionAuthority.ROLE_AGENT.asAuthority());
        request.setParameter("pipelineName", "cruise");
        request.setMethod("post");
        assertThat(permissionInterceptor.preHandle(request, response, null)).isTrue();
        verifyNoInteractions(securityService);
    }

    @Test
    public void shouldCheckPermissionsForUsersNamedLikeAgents() throws Exception {
        loginAs(request, "_go_agent_uuid", SessionAuthority.ROLE_USER.asAuthority());
        request.setParameter("pipelineName", "cruise");
        request.setMethod("get");
        assertThat(permissionInterceptor.preHandle(request, response, null)).isFalse();
        assertThat(response.getStatus()).isEqualTo(403);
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
