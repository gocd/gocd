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
import org.eclipse.jetty.compression.server.CompressionConfig;
import org.eclipse.jetty.ee8.nested.ContextHandler;
import org.eclipse.jetty.ee8.nested.Request;
import org.eclipse.jetty.ee8.webapp.WebAppConfiguration;
import org.eclipse.jetty.ee8.webapp.WebAppContext;
import org.eclipse.jetty.ee8.webapp.WebInfConfiguration;
import org.eclipse.jetty.ee8.webapp.WebXmlConfiguration;
import org.eclipse.jetty.ee8.websocket.server.config.JettyWebSocketConfiguration;
import org.eclipse.jetty.http.HttpCookie;
import org.eclipse.jetty.http.HttpFields;
import org.eclipse.jetty.jmx.MBeanContainer;
import org.eclipse.jetty.server.*;
import org.eclipse.jetty.server.handler.ContextHandlerCollection;
import org.eclipse.jetty.util.thread.QueuedThreadPool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.org.webcompere.systemstubs.jupiter.SystemStub;
import uk.org.webcompere.systemstubs.jupiter.SystemStubsExtension;
import uk.org.webcompere.systemstubs.properties.SystemProperties;

import javax.servlet.SessionCookieConfig;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.mockito.Mockito.*;

@ExtendWith(SystemStubsExtension.class)
@ExtendWith(MockitoExtension.class)
public class JettyServerTest {
    private Server server;
    @Mock(strictness = Mock.Strictness.LENIENT)
    private SystemEnvironment systemEnvironment;

    @SystemStub
    private SystemProperties systemProperties;

    private JettyServer jettyServer;

    @TempDir
    File configDir;

    @TempDir
    Path warDir;

    @BeforeEach
    public void setUp() {
        // A real (but never started) server, so contexts can be deployed into it, spied upon to verify its configuration
        server = spy(new Server(new QueuedThreadPool(1)));

        when(systemEnvironment.getServerPort()).thenReturn(1234);
        when(systemEnvironment.getCruiseWar()).thenReturn("cruise.war");
        when(systemEnvironment.getParentLoaderPriority()).thenReturn(true);
        when(systemEnvironment.isDevMode()).thenReturn(false);
        when(systemEnvironment.get(SystemEnvironment.RESPONSE_BUFFER_SIZE)).thenReturn(1000);
        when(systemEnvironment.get(SystemEnvironment.GO_SERVER_CONNECTION_IDLE_TIMEOUT_IN_MILLIS)).thenReturn(2000L);
        when(systemEnvironment.configDir()).thenReturn(configDir);
        when(systemEnvironment.getJettyConfigFile()).thenReturn(new File("foo"));
        when(systemEnvironment.isSessionCookieSecure()).thenReturn(false);
        when(systemEnvironment.sessionTimeoutInSeconds()).thenReturn(1234);
        when(systemEnvironment.sessionCookieMaxAgeInSeconds()).thenReturn(5678);

        jettyServer = new JettyServer(systemEnvironment, server);
        JettyServer.JETTY_XML_LOCATION_IN_JAR = "config";
    }

    @AfterEach
    public void tearDown() throws Exception {
        if (server.getHandler() instanceof ContextHandlerCollection contexts) {
            for (Handler handler : contexts.getHandlers()) {
                handler.stop();
            }
        }
    }

    @Test
    public void shouldAddMBeanContainerAsEventListener() throws Exception {
        ArgumentCaptor<MBeanContainer> captor = ArgumentCaptor.forClass(MBeanContainer.class);
        jettyServer.configure();

        verify(server, atLeastOnce()).addEventListener(captor.capture());
        assertThat(captor.getAllValues()).filteredOn(MBeanContainer.class::isInstance).isNotEmpty()
            .allSatisfy(listener -> assertThat(listener.getMBeanServer()).isNotNull());
    }

    @Test
    public void shouldAddHttpSocketConnector() throws Exception {
        ArgumentCaptor<Connector> captor = ArgumentCaptor.forClass(Connector.class);
        jettyServer.configure();

        verify(server, times(1)).addConnector(captor.capture());

        assertThat(captor.getValue()).asInstanceOf(type(ServerConnector.class))
            .satisfies(connector -> {
                assertThat(connector.getServer()).isEqualTo(server);
                assertThat(connector.getConnectionFactories()).singleElement().isInstanceOf(HttpConnectionFactory.class);
                assertThat(connector.getIdleTimeout()).isEqualTo(2000L);
            });
    }

    @Test
    public void shouldDeployContextsInOrderAtServerLevel() throws Exception {
        useStartableWebApp();
        withStartedServer((startedServer, port) ->
            assertThat(startedServer.getHandler()).asInstanceOf(type(ContextHandlerCollection.class))
                .satisfies(contexts -> assertThat(contexts.getHandlers())
                    .extracting(handler -> (Object) ((ContextHandler.CoreContextHandler) handler).getContextHandler().getClass())
                    .containsExactly(GoServerLoadingIndicationHandler.class, WebAppContext.class, AssetsContextHandler.class)));
    }

    @Test
    public void shouldNotDeployAssetsContextInDevelopmentMode() throws Exception {
        when(systemEnvironment.isDevMode()).thenReturn(true);
        useStartableWebApp();
        jettyServer.configure();
        jettyServer.startHandlers();

        assertThat(getLoadedHandlers()).containsOnlyKeys(GoServerLoadingIndicationHandler.class, WebAppContext.class);
    }

    @Test
    public void shouldStartDeployedContextsAndStopThemWithTheServer() throws Exception {
        useStartableWebApp();
        withStartedServer((startedServer, port) -> {
            ContextHandlerCollection contexts = (ContextHandlerCollection) startedServer.getHandler();
            assertThat(contexts.getHandlers()).hasSize(3).allSatisfy(handler -> {
                assertThat(contexts.isManaged(handler)).isTrue();
                assertThat(handler.isStarted()).isTrue();
            });

            startedServer.stop();
            assertThat(contexts.getHandlers()).allSatisfy(handler -> assertThat(handler.isStopped()).isTrue());
        });
    }

    @Test
    public void shouldRenderErrorPageForRequestsRejectedBeforeReachingAnyContext() throws Exception {
        withStartedServer((startedServer, port) -> {
            HttpURLConnection connection = (HttpURLConnection) URI.create("http://localhost:" + port + "/go/50%25").toURL().openConnection();
            assertThat(connection.getResponseCode()).isEqualTo(400);
            assertThat(new String(connection.getErrorStream().readAllBytes(), UTF_8))
                .contains("<h1>400</h1>")
                .contains("<h2>Bad Request</h2>");
        });
    }

    private interface StartedServerAssertion {
        void verify(Server startedServer, int port) throws Exception;
    }

    private void withStartedServer(StartedServerAssertion assertion) throws Exception {
        when(systemEnvironment.getServerPort()).thenReturn(0);
        Server startableServer = new Server();
        JettyServer startableJettyServer = new JettyServer(systemEnvironment, startableServer);
        try {
            startableJettyServer.configure();
            startableJettyServer.start();
            assertion.verify(startableServer, ((ServerConnector) startableServer.getConnectors()[0]).getLocalPort());
        } finally {
            startableServer.stop();
        }
    }

    /**
     * Uses a minimal exploded war that the web app can start from, rather than the default (non-existent) cruise.war
     */
    private void useStartableWebApp() throws IOException {
        Path webInf = Files.createDirectories(warDir.resolve("WEB-INF"));
        Files.createDirectories(webInf.resolve("rails/public/assets"));
        Files.writeString(webInf.resolve("web.xml"), """
            <web-app xmlns="http://xmlns.jcp.org/xml/ns/javaee" version="4.0">
              <context-param><param-name>rails.root</param-name><param-value>/WEB-INF/rails</param-value></context-param>
            </web-app>
            """);
        when(systemEnvironment.getCruiseWar()).thenReturn(warDir.toString());
    }

    @Test
    public void shouldReportNotStartedRatherThanThrowWhenWebAppFailsToStart() throws Exception {
        jettyServer.configure();
        jettyServer.startHandlers(); // The war does not exist, so the web app cannot start

        assertThat(jettyServer.hasStarted()).isFalse();
        assertThat(jettyServer.getUnavailableException()).isNotNull();
        assertThat(getLoadedHandlers()).containsOnlyKeys(GoServerLoadingIndicationHandler.class, WebAppContext.class);
    }

    @Test
    public void shouldAddRootRequestHandler() throws Exception {
        jettyServer.configure();
        jettyServer.startHandlers();

        ContextHandler rootRequestHandler = getLoadedHandlers().get(GoServerLoadingIndicationHandler.class);
        assertThat(rootRequestHandler.getContextPath()).isEqualTo("/");
    }

    @Test
    public void shouldAddDefaultHeadersForRootContext() throws Exception {
        jettyServer.configure();
        jettyServer.startHandlers();

        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getWriter()).thenReturn(mock(PrintWriter.class));

        HttpServletRequest request = mock(HttpServletRequest.class);

        Request baseRequest = mock(Request.class);
        when(baseRequest.getHttpFields()).thenReturn(HttpFields.EMPTY);

        ContextHandler rootPathHandler = getLoadedHandlers().get(GoServerLoadingIndicationHandler.class);
        rootPathHandler.getHandler().handle("/something", baseRequest, request, response);

        verify(response).setHeader("X-Content-Type-Options", "nosniff");
        verify(response).setHeader("Content-Security-Policy", "frame-ancestors 'self'");
        verify(response).setHeader("Referrer-Policy", "strict-origin-when-cross-origin");
        verify(response).setHeader("Cross-Origin-Opener-Policy", "same-origin");
        verify(response, never()).setHeader(eq("X-XSS-Protection"), anyString());
        verify(response, never()).setHeader(eq("X-UA-Compatible"), anyString());
    }

    @Test
    public void shouldServeAssetsFromTheStartedWebApp() throws Exception {
        useStartableWebApp();
        Files.writeString(warDir.resolve("WEB-INF/rails/public/assets/application.css"), "body { color: red; }".repeat(100));

        withStartedServer((startedServer, port) -> {
            HttpURLConnection connection = (HttpURLConnection) URI.create("http://localhost:" + port + "/go/assets/application.css").toURL().openConnection();
            connection.setRequestProperty("Accept-Encoding", "gzip");
            assertThat(connection.getResponseCode()).isEqualTo(200);
            assertThat(connection.getHeaderField("Cache-Control")).isEqualTo("max-age=31536000,public");
            assertThat(connection.getHeaderField("ETag")).isNull();
            assertThat(connection.getHeaderField("Content-Encoding")).isEqualTo("gzip");

            HttpURLConnection missing = (HttpURLConnection) URI.create("http://localhost:" + port + "/go/assets/missing.css").toURL().openConnection();
            assertThat(missing.getResponseCode()).isEqualTo(404);

            HttpURLConnection directory = (HttpURLConnection) URI.create("http://localhost:" + port + "/go/assets/").toURL().openConnection();
            assertThat(directory.getResponseCode()).isEqualTo(403); // No directory listings
        });
    }

    @Test
    public void shouldAddWebAppContextHandler() throws Exception {
        jettyServer.configure();
        jettyServer.startHandlers();

        WebAppContext webAppContext = (WebAppContext) getLoadedHandlers().get(WebAppContext.class);

        assertThat(webAppContext.getConfigurationClasses()).containsExactlyInAnyOrder(
            WebInfConfiguration.class.getCanonicalName(),
            WebXmlConfiguration.class.getCanonicalName(),
            WebAppConfiguration.class.getCanonicalName(),
            JettyWebSocketConfiguration.class.getCanonicalName()
        );
        assertThat(webAppContext.getContextPath()).isEqualTo("/go");
        assertThat(webAppContext.getWar()).isEqualTo("cruise.war");
        assertThat(webAppContext.isParentLoaderPriority()).isTrue();
        assertThat(webAppContext.getDefaultsDescriptor()).isEqualTo("jar:" + new File("cruise.war").getAbsoluteFile().toURI() + "!/WEB-INF/webdefault.xml");
    }

    @Test
    public void shouldSetSessionMaxInactiveInterval() throws Exception {
        jettyServer.configure();
        jettyServer.setSessionConfig();
        jettyServer.startHandlers();

        WebAppContext webAppContext = (WebAppContext) getLoadedHandlers().get(WebAppContext.class);
        assertThat(webAppContext.getSessionHandler().getMaxInactiveInterval()).isEqualTo(1234);
    }

    @Test
    public void shouldSetSessionCookieConfig() throws Exception {
        when(systemEnvironment.isSessionCookieSecure()).thenReturn(true);
        jettyServer.configure();
        jettyServer.setSessionConfig();
        jettyServer.startHandlers();

        WebAppContext webAppContext = (WebAppContext) getLoadedHandlers().get(WebAppContext.class);
        SessionCookieConfig sessionCookieConfig = webAppContext.getSessionHandler().getSessionCookieConfig();
        assertThat(sessionCookieConfig.isHttpOnly()).isTrue();
        assertThat(sessionCookieConfig.isSecure()).isTrue();
        assertThat(sessionCookieConfig.getMaxAge()).isEqualTo(5678);
        assertThat(webAppContext.getSessionHandler().getSameSite()).isEqualTo(HttpCookie.SameSite.LAX);

        when(systemEnvironment.isSessionCookieSecure()).thenReturn(false);
        jettyServer.setSessionConfig();
        assertThat(sessionCookieConfig.isSecure()).isFalse();
    }

    @Test
    public void shouldSetInitParams() throws Exception {
        jettyServer.configure();
        jettyServer.setInitParameter("name", "value");
        jettyServer.startHandlers();

        WebAppContext webAppContext = (WebAppContext) getLoadedHandlers().get(WebAppContext.class);
        assertThat(webAppContext.getInitParameter("name")).isEqualTo("value");
    }

    @Test
    public void shouldReplaceJettyXmlIfItDoesNotContainCorrespondingJettyVersionNumber(@TempDir Path temporaryFolder) throws IOException {
        Path jettyXml = Files.createFile(temporaryFolder.resolve("jetty.xml"));
        when(systemEnvironment.getJettyConfigFile()).thenReturn(jettyXml.toFile());

        String originalContent = "jetty-v6.2.3\nsome other local changes";
        Files.writeString(jettyXml, originalContent, UTF_8);
        jettyServer.replaceJettyXmlIfItBelongsToADifferentVersion(systemEnvironment.getJettyConfigFile());
        try (InputStream configStream = Objects.requireNonNull(getClass().getResourceAsStream("config/jetty.xml"))) {
            assertThat(Files.readString(jettyXml, UTF_8)).isEqualTo(new String(configStream.readAllBytes(), UTF_8));
        }
    }

    @Test
    public void shouldNotReplaceJettyXmlIfItAlreadyContainsCorrespondingVersionNumber(@TempDir Path temporaryFolder) throws IOException {
        Path jettyXml = Files.createFile(temporaryFolder.resolve("jetty.xml"));
        when(systemEnvironment.getJettyConfigFile()).thenReturn(jettyXml.toFile());

        String originalContent = JettyServer.JETTY_CONFIG_VERSION + "\nsome other local changes";
        Files.writeString(jettyXml, originalContent, UTF_8);
        jettyServer.replaceJettyXmlIfItBelongsToADifferentVersion(systemEnvironment.getJettyConfigFile());
        assertThat(Files.readString(jettyXml, UTF_8)).isEqualTo(originalContent);
    }

    @Test
    public void shouldConfigureRequestLogAndFormLimitsFromPackagedJettyXml() throws Exception {
        Path jettyXml = Files.copy(Path.of("../server/config/jetty.xml"), configDir.toPath().resolve("jetty.xml")); // as packaged
        when(systemEnvironment.getJettyConfigFile()).thenReturn(jettyXml.toFile());

        jettyServer.configure();

        assertThat(server.getRequestLog()).asInstanceOf(type(CustomRequestLog.class))
            .satisfies(requestLog -> assertThat(requestLog.getIgnorePaths()).contains("/go/assets/*"));

        jettyServer.startHandlers();
        WebAppContext webAppContext = (WebAppContext) getLoadedHandlers().get(WebAppContext.class);
        assertThat(webAppContext.getMaxFormContentSize()).isEqualTo(30_000_000);
    }

    @Test
    public void shouldSetErrorHandlerForServer() throws Exception {
        jettyServer.configure();
        assertThat(server.getErrorHandler()).isInstanceOf(JettyCustomErrorPageHandler.ServerLevel.class);
    }

    @Test
    public void shouldSetErrorHandlerForWebAppContext() throws Exception {
        jettyServer.configure();
        jettyServer.startHandlers();

        WebAppContext webAppContext = (WebAppContext) getLoadedHandlers().get(WebAppContext.class);
        assertThat(webAppContext.getErrorHandler()).isInstanceOf(JettyCustomErrorPageHandler.class);
    }

    @Test
    public void shouldAddCompressionHandlerAtWebAppContextLevel() throws Exception {
        jettyServer.configure();
        jettyServer.startHandlers();

        WebAppContext webAppContext = (WebAppContext) getLoadedHandlers().get(WebAppContext.class);
        assertThat(webAppContext.getCoreContextHandler().getHandler()).isInstanceOf(CompressionHandler.class);
    }

    @Test
    public void shouldCompressResponsesForGoCDContent() {
        CompressionHandler handler = JettyServer.compressionHandler();

        CompressionConfig config = handler.getConfiguration("/");
        assertThat(config.getCompressIncludeMethods()).containsExactlyInAnyOrder("HEAD", "GET", "POST", "PUT", "PATCH", "DELETE");
        assertThat(config.getCompressIncludeMimeTypes()).contains("application/vnd.go.cd+json", "application/vnd.go.cd.v20+json", "text/html");
    }

    private Map<Class<? extends ContextHandler>, ContextHandler> getLoadedHandlers() {
        Map<Class<? extends ContextHandler>, ContextHandler> handlerTypeToHandler = new HashMap<>();
        for (Handler handler : ((ContextHandlerCollection) server.getHandler()).getHandlers()) {
            ContextHandler context = ((ContextHandler.CoreContextHandler) handler).getContextHandler();
            handlerTypeToHandler.put(context.getClass(), context);
        }
        return handlerTypeToHandler;
    }
}
