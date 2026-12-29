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

import com.thoughtworks.go.server.newsecurity.filters.IsolatedArtifactTokenFilter;
import com.thoughtworks.go.server.security.IsolatedArtifactTokens;
import com.thoughtworks.go.util.SystemEnvironment;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

class IsolatedTokenBasedFilterChainTest {
    private final IsolatedTokenBasedFilterChain filterChain = new IsolatedTokenBasedFilterChain(
        new IsolatedArtifactTokenFilter(new IsolatedArtifactTokens(new SystemEnvironment()), null));
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final MockFilterChain chain = new MockFilterChain();

    @Test
    void shouldAllowIsolatedArtifactsToReadUsingCustomHeaders() throws Exception {
        MockHttpServletRequest request = request("OPTIONS");
        request.addHeader("Access-Control-Request-Method", "GET");
        request.addHeader("Access-Control-Request-Headers", "x-requested-with");

        filterChain.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Access-Control-Allow-Origin")).isEqualTo("*");
        assertThat(response.getHeader("Access-Control-Allow-Headers")).isEqualTo("x-requested-with");
        assertThat(chain.getRequest()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE", "HEAD"})
    void shouldOnlyAllowReadingIsolatedArtifacts(String method) throws Exception {
        filterChain.doFilter(request(method), response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(chain.getRequest()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/isolated", "/isolated/token", "/isolated/token/api/version", "/isolated/files/up42/1/stage/1/job/index.html"})
    void shouldDenyAnythingOtherThanIsolatedArtifacts(String path) throws Exception {
        filterChain.doFilter(request("GET", path), response, chain);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(chain.getRequest()).isNull();
    }

    private static MockHttpServletRequest request(String method) {
        return request(method, "/isolated/token/files/up42/1/stage/1/job/index.html");
    }

    private static MockHttpServletRequest request(String method, String path) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/go" + path);
        request.setContextPath("/go");
        request.setServletPath(path);
        request.addHeader("Origin", "null");
        return request;
    }
}
