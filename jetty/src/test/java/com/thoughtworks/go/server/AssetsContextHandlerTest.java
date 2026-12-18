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
package com.thoughtworks.go.server;

import com.thoughtworks.go.util.SystemEnvironment;
import org.eclipse.jetty.compression.server.CompressionHandler;
import org.eclipse.jetty.ee8.nested.AbstractHandler;
import org.eclipse.jetty.ee8.nested.Request;
import org.eclipse.jetty.ee8.nested.ResourceHandler;
import org.eclipse.jetty.util.resource.ResourceFactory;
import org.eclipse.jetty.ee8.webapp.WebAppContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class AssetsContextHandlerTest {

    private AssetsContextHandler handler;
    @Mock
    private SystemEnvironment systemEnvironment;
    @Mock
    private WebAppContext webAppContext;

    @BeforeEach
    public void setUp() throws Exception {
        when(webAppContext.getInitParameter("rails.root")).thenReturn("/rails.root");
        when(webAppContext.getWebInf()).thenReturn(ResourceFactory.root().newResource("WEB-INF"));
        handler = new AssetsContextHandler(systemEnvironment);

        handler.init(webAppContext);
    }

    @Test
    public void shouldSetHeadersAndBaseDirectory() {
        assertThat(handler.getContextPath()).isEqualTo("/go/assets");
        assertThat(handler.getCoreContextHandler().getHandler()).isInstanceOf(CompressionHandler.class);
        assertThat(handler.getHandler()).isInstanceOf(AssetsContextHandler.AssetsHandler.class);
        ResourceHandler resourceHandler = handler.getAssetsHandler().getResourceHandler();
        assertThat(handler.getAssetsHandler().getHandler()).isSameAs(resourceHandler);
        assertThat(resourceHandler.getCacheControl()).isEqualTo("max-age=31536000,public");
        assertThat(resourceHandler.getBaseResource().getPath()).isEqualTo(new File("WEB-INF/rails.root/public/assets").toPath().toAbsolutePath());
    }

    @Test
    public void shouldPassOverHandlingToResourceHandler() throws Exception {
        RecordingHandler resourceHandler = new RecordingHandler();
        handler.getAssetsHandler().setHandler(resourceHandler);

        handler.getHandler().handle("/go/assets/junk", mock(Request.class), mock(HttpServletRequest.class), mock(HttpServletResponse.class));
        assertThat(resourceHandler.handledTarget).isEqualTo("/go/assets/junk");
    }

    @Test
    public void shouldNotHandleForDevelopmentMode() throws Exception {
        when(systemEnvironment.isDevMode()).thenReturn(true);
        RecordingHandler resourceHandler = new RecordingHandler();
        handler.getAssetsHandler().setHandler(resourceHandler);

        handler.getHandler().handle("/go/assets/junk", mock(Request.class), mock(HttpServletRequest.class), mock(HttpServletResponse.class));
        assertThat(resourceHandler.handledTarget).isNull();
    }

    private static class RecordingHandler extends AbstractHandler {
        private String handledTarget;

        @Override
        public void handle(String target, Request baseRequest, HttpServletRequest request, HttpServletResponse response) {
            handledTarget = target;
        }
    }
}
