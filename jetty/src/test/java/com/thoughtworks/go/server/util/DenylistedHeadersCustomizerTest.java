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
package com.thoughtworks.go.server.util;

import org.eclipse.jetty.ee8.servlet.ServletContextHandler;
import org.eclipse.jetty.ee8.servlet.ServletHolder;
import org.eclipse.jetty.server.HttpConfiguration;
import org.eclipse.jetty.server.HttpConnectionFactory;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;

class DenylistedHeadersCustomizerTest {
    private Server server;
    private ServerConnector connector;

    @BeforeEach
    void setUp() throws Exception {
        server = new Server();
        HttpConfiguration httpConfig = new HttpConfiguration();
        httpConfig.addCustomizer(new DenylistedHeadersCustomizer());
        connector = new ServerConnector(server, new HttpConnectionFactory(httpConfig));
        server.addConnector(connector);

        ServletContextHandler context = new ServletContextHandler();
        context.addServlet(new ServletHolder(new HttpServlet() {
            @Override
            protected void service(HttpServletRequest req, HttpServletResponse resp) throws IOException {
                String header = req.getParameter("header");
                resp.getWriter().print(String.join(",",
                    req.getMethod(),
                    String.valueOf(req.getHeader(header)),
                    String.valueOf(Collections.list(req.getHeaders(header))),
                    String.valueOf(Collections.list(req.getHeaderNames()).stream().anyMatch(header::equalsIgnoreCase)),
                    req.getHeader("X-Other")));
            }
        }), "/*");
        server.setHandler(context);
        server.start();
    }

    @AfterEach
    void tearDown() throws Exception {
        server.stop();
    }

    @ParameterizedTest
    @ValueSource(strings = {"X-HTTP-Method-Override", "x-http-method-override", "X-HTTP-Method", "X-Method-Override"})
    void shouldRemoveDenylistedHeadersBeforeTheyReachServlets(String header) throws Exception {
        assertThat(get(header, "POST")).isEqualTo("GET,null,[],false,other");
    }

    @Test
    void shouldLeaveOtherHeadersUnchanged() throws Exception {
        assertThat(get("X-Another", "POST")).isEqualTo("GET,POST,[POST],true,other");
    }

    private String get(String header, String value) throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + connector.getLocalPort() + "/?header=" + header))
                .header(header, value)
                .header("X-Other", "other")
                .build();
            return client.send(request, HttpResponse.BodyHandlers.ofString()).body();
        }
    }
}
