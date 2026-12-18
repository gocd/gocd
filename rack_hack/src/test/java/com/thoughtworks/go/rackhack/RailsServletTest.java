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
package com.thoughtworks.go.rackhack;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import javax.servlet.http.HttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class RailsServletTest {

    @Test
    void shouldPresentTheOriginalPathAndUrl() {
        HttpServletRequest request = new RailsServlet.OriginalPathRequest(request("/go/rails/pipelines/my%20pipeline/1", "status=all"));

        assertThat(request.getRequestURI()).isEqualTo("/go/pipelines/my%20pipeline/1");
        assertThat(request.getRequestURL()).hasToString("https://gocd.example.com:8154/go/pipelines/my%20pipeline/1");
        assertThat(request.getQueryString()).isEqualTo("status=all");
        assertThat(request.getContextPath()).isEqualTo("/go");
    }

    @Test
    void shouldOnlyRemoveTheForwardingPrefix() {
        HttpServletRequest request = new RailsServlet.OriginalPathRequest(request("/go/pipelines/rails/go/rails/x", null));

        assertThat(request.getRequestURI()).isEqualTo("/go/pipelines/rails/go/rails/x");
        assertThat(request.getRequestURL()).hasToString("https://gocd.example.com:8154/go/pipelines/rails/go/rails/x");
    }

    private static MockHttpServletRequest request(String uri, String query) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setScheme("https");
        request.setServerName("gocd.example.com");
        request.setServerPort(8154);
        request.setContextPath("/go");
        request.setQueryString(query);
        return request;
    }
}
