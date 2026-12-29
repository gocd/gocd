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
package com.thoughtworks.go.server.newsecurity.filters;

import com.thoughtworks.go.domain.JobIdentifier;
import com.thoughtworks.go.server.newsecurity.utils.SessionUtils;
import com.thoughtworks.go.server.security.IsolatedArtifactTokens;
import com.thoughtworks.go.server.security.SessionAuthority;
import com.thoughtworks.go.server.security.IsolatedArtifactsAuthority;
import com.thoughtworks.go.server.security.userdetail.GoUserPrincipal;
import com.thoughtworks.go.server.service.UserService;
import com.thoughtworks.go.util.SystemEnvironment;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.servlet.FilterChain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class IsolatedArtifactTokenFilterTest {
    private final UserService userService = mock(UserService.class);
    private final IsolatedArtifactTokens tokens = new IsolatedArtifactTokens(new SystemEnvironment());
    private final IsolatedArtifactTokenFilter filter = new IsolatedArtifactTokenFilter(tokens, userService);
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final FilterChain chain = mock(FilterChain.class);

    @BeforeEach
    void setUp() {
        when(userService.isExistingAndEnabled("bob")).thenReturn(true);
    }

    @Test
    void shouldActAsUserOnlyForTheRequestWithoutCreatingSession() throws Exception {
        MockHttpServletRequest request = request(validToken());
        doAnswer(invocation -> {
            assertThat(SessionUtils.getCurrentUser().getUsername()).isEqualTo("bob");
            assertThat(SessionUtils.getCurrentUser().getAuthorities()).containsExactly(new IsolatedArtifactsAuthority("up42/1/stage/1/job"));
            return null;
        }).when(chain).doFilter(any(), any());

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        assertThat(SessionUtils.getCurrentUser().getUsername()).isEqualTo("anonymous");
        assertThat(request.getSession(false)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/files/up42/2/stage/1/job/index.html", "/files/up42/1/stage/1/job2/index.html", "/files/up42/latest/stage/1/job/index.html", "/files/up42/1/stage/1/job", "/%66iles/up42/1/stage/1/job/index.html"})
    void shouldDenyArtifactsOfOtherJobs(String path) throws Exception {
        filter.doFilter(request(validToken(), path), response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(chain);
    }

    @Test
    void shouldDenyInvalidTokens() throws Exception {
        filter.doFilter(request("invalid"), response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(chain);
    }

    @Test
    void shouldDenyTokensOfDisabledOrDeletedUsers() throws Exception {
        String token = validToken();
        when(userService.isExistingAndEnabled("bob")).thenReturn(false);

        filter.doFilter(request(token), response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        verifyNoInteractions(chain);
    }

    @Test
    void shouldAllowTokensOfAnonymousUsers() throws Exception {
        MockHttpServletRequest request = request(validToken(new GoUserPrincipal("anonymous", "anonymous", SessionAuthority.ROLE_ANONYMOUS)));

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
    }

    @Test
    void shouldRedirectBrowsersWithInvalidTokensToAuthenticateAgain() throws Exception {
        MockHttpServletRequest request = request("invalid");
        request.addHeader("Accept", "text/html");
        request.setQueryString("x=y");

        filter.doFilter(request, response, chain);

        assertThat(response.getRedirectedUrl()).isEqualTo("/go/files/up42/1/stage/1/job/a%20b/%C3%BC%2B.html?x=y");
        verifyNoInteractions(chain);
    }

    @Test
    void shouldRedirectBrowsersOpeningArtifactsOfOtherJobsToAuthenticateAgain() throws Exception {
        MockHttpServletRequest request = request(validToken(), "/files/up42/2/stage/1/job/index.html");
        request.addHeader("Accept", "text/html");

        filter.doFilter(request, response, chain);

        assertThat(response.getRedirectedUrl()).isEqualTo("/go/files/up42/2/stage/1/job/index.html");
        verifyNoInteractions(chain);
    }

    private String validToken() {
        return validToken(new GoUserPrincipal("bob", "Bob", SessionAuthority.ROLE_USER));
    }

    private String validToken(GoUserPrincipal user) {
        return tokens.issue("session", user, new JobIdentifier("up42", 1, "1", "stage", "1", "job"));
    }

    private static MockHttpServletRequest request(String token) {
        return request(token, "/files/up42/1/stage/1/job/a%20b/%C3%BC%2B.html");
    }

    private static MockHttpServletRequest request(String token, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/go/isolated/" + token + path);
        request.setContextPath("/go");
        return request;
    }
}
