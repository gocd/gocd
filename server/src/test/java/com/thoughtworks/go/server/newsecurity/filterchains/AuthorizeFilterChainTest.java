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
package com.thoughtworks.go.server.newsecurity.filterchains;

import com.thoughtworks.go.http.mocks.HttpRequestBuilder;
import com.thoughtworks.go.server.newsecurity.SessionUtilsHelper;
import com.thoughtworks.go.server.newsecurity.filters.AllowAllAccessFilter;
import com.thoughtworks.go.server.newsecurity.handlers.BasicAuthenticationWithChallengeFailureResponseHandler;
import com.thoughtworks.go.server.newsecurity.handlers.GenericAccessDeniedHandler;
import com.thoughtworks.go.server.security.SessionAuthority;
import com.thoughtworks.go.server.service.SecurityService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import java.io.IOException;

import static com.thoughtworks.go.http.mocks.MockHttpServletResponseAssert.assertThat;
import static com.thoughtworks.go.server.newsecurity.utils.SessionUtils.unsetCurrentUser;
import static org.mockito.Mockito.*;

class AuthorizeFilterChainTest {
    private MockHttpServletResponse response;
    private FilterChain filterChain;
    private AuthorizeFilterChain authorizeFilterChain;

    @BeforeEach
    void setUp() {
        response = new MockHttpServletResponse();
        filterChain = mock(FilterChain.class);

        SecurityService securityService = mock(SecurityService.class);
        when(securityService.isSecurityEnabled()).thenReturn(true);

        authorizeFilterChain = new AuthorizeFilterChain(
            new AllowAllAccessFilter(),
            new BasicAuthenticationWithChallengeFailureResponseHandler(securityService),
            new GenericAccessDeniedHandler(securityService));
    }

    @AfterEach
    void tearDown() {
        unsetCurrentUser();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "/files/pipeline/1/stage/1/job/testoutput/index.html",
        "/files/pipeline/1/stage/1/job/testoutput/foo.js",
        "/files/pipeline/1/stage/1/job/cruise-output/console.log",
    })
    void shouldRedirectAnonymousArtifactRequestsToLoginWithoutBasicAuthChallenge(String url) throws ServletException, IOException {
        MockHttpServletRequest request = HttpRequestBuilder.GET(url).build();
        SessionUtilsHelper.loginAsAnonymous(request);

        authorizeFilterChain.doFilter(request, response, filterChain);

        assertThat(response)
            .redirectsTo("/go/auth/login")
            .doesNotContainHeader("WWW-Authenticate");
        verifyNoInteractions(filterChain);
    }

    @Test
    void shouldAllowAuthenticatedUsersToAccessArtifacts() throws ServletException, IOException {
        MockHttpServletRequest request = HttpRequestBuilder.GET("/files/pipeline/1/stage/1/job/testoutput/foo.js").build();
        SessionUtilsHelper.loginAs(request, "bob", SessionAuthority.ROLE_USER.asAuthority());

        authorizeFilterChain.doFilter(request, response, filterChain);

        verify(filterChain).doFilter(any(), any());
        assertThat(response).isOk();
    }

    @Test
    void shouldContinueToChallengeAnonymousApiRequests() throws ServletException, IOException {
        MockHttpServletRequest request = HttpRequestBuilder.GET("/api/foo").build();
        SessionUtilsHelper.loginAsAnonymous(request);

        authorizeFilterChain.doFilter(request, response, filterChain);

        assertThat(response)
            .isUnauthorized()
            .hasHeader("WWW-Authenticate", "Basic realm=\"GoCD\"");
        verifyNoInteractions(filterChain);
    }
}
