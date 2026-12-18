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

import com.thoughtworks.go.server.util.GoPlainSocketConnector;
import com.thoughtworks.go.util.SystemEnvironment;
import org.eclipse.jetty.compression.gzip.GzipCompression;
import org.eclipse.jetty.compression.server.CompressionConfig;
import org.eclipse.jetty.compression.server.CompressionHandler;
import org.eclipse.jetty.ee8.nested.ContextHandler;
import org.eclipse.jetty.ee8.nested.SessionHandler;
import org.eclipse.jetty.ee8.webapp.*;
import org.eclipse.jetty.ee8.websocket.server.config.JettyWebSocketConfiguration;
import org.eclipse.jetty.ee8.websocket.server.config.JettyWebSocketServletContainerInitializer;
import org.eclipse.jetty.http.HttpCookie;
import org.eclipse.jetty.jmx.MBeanContainer;
import org.eclipse.jetty.server.Connector;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.handler.ContextHandlerCollection;
import org.eclipse.jetty.util.resource.PathResourceFactory;
import org.eclipse.jetty.util.thread.QueuedThreadPool;
import org.eclipse.jetty.xml.XmlConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.management.MBeanServer;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.util.Objects;
import java.util.stream.Stream;

import static com.thoughtworks.go.util.SystemEnvironment.WEBAPP_CONTEXT_PATH;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

public class JettyServer extends AppServer {
    static String JETTY_XML_LOCATION_IN_JAR = "/defaultFiles/config";
    static final String JETTY_CONFIG_VERSION = "jetty-config-gocd-v12";
    private static final Logger LOG = LoggerFactory.getLogger(JettyServer.class);
    private static final String JETTY_XML = "jetty.xml";
    private final Server server;
    private final ContextHandlerCollection contexts = new ContextHandlerCollection();
    private WebAppContext webAppContext;

    public JettyServer(SystemEnvironment systemEnvironment) {
        this(systemEnvironment, new Server(threadPool()));
    }

    private static QueuedThreadPool threadPool() {
        QueuedThreadPool pool = new QueuedThreadPool();
        pool.setName("Jetty");
        return pool;
    }

    JettyServer(SystemEnvironment systemEnvironment, Server server) {
        super(systemEnvironment);
        systemEnvironment.set(SystemEnvironment.JETTY_XML_FILE_NAME, JETTY_XML);
        this.server = server;
    }

    @Override
    public void configure() throws Exception {
        server.addEventListener(mbeans());
        server.addConnector(plainConnector());

        webAppContext = createWebAppContext();

        webAppContext.setErrorHandler(new JettyCustomErrorPageHandler());
        webAppContext.insertHandler(compressionHandler());
        server.setErrorHandler(new JettyCustomErrorPageHandler.ServerLevel());
        server.setHandler(contexts);

        performCustomConfiguration();
        applyServerLevelFormLimits();
    }

    /**
     * Jetty 12 contexts no longer read the max form content size from the server attributes (where jetty.xml sets it),
     * so apply it to the web app explicitly.
     */
    private void applyServerLevelFormLimits() {
        Object maxFormContentSize = server.getAttribute(ContextHandler.MAX_FORM_CONTENT_SIZE_KEY);
        if (maxFormContentSize != null) {
            webAppContext.setMaxFormContentSize(Integer.parseInt(maxFormContentSize.toString()));
        }
    }

    /**
     * Gzip-only response compression, matching the previous GzipHandler configuration. Other compressions (e.g. brotli,
     * zstd) need native libraries.
     */
    static CompressionHandler compressionHandler() {
        CompressionConfig.Builder config = CompressionConfig.builder();
        Stream.of(
            "application/javascript",
            "application/json",
            "application/vnd.go.cd+json",
            "application/vnd.go.cd.v1+json",
            "application/vnd.go.cd.v2+json",
            "application/vnd.go.cd.v3+json",
            "application/vnd.go.cd.v4+json",
            "application/vnd.go.cd.v5+json",
            "application/vnd.go.cd.v6+json",
            "application/vnd.go.cd.v7+json",
            "application/vnd.go.cd.v8+json",
            "application/vnd.go.cd.v9+json",
            "application/vnd.go.cd.v10+json",
            "application/vnd.go.cd.v11+json",
            "application/vnd.go.cd.v12+json",
            "application/vnd.go.cd.v13+json",
            "application/vnd.go.cd.v14+json",
            "application/vnd.go.cd.v15+json",
            "application/vnd.go.cd.v16+json",
            "application/vnd.go.cd.v17+json",
            "application/vnd.go.cd.v18+json",
            "application/vnd.go.cd.v19+json",
            "application/vnd.go.cd.v20+json",
            "application/xhtml+xml",
            "image/svg+xml",
            "text/css",
            "text/html",
            "text/plain",
            "text/xml"
        ).forEach(config::compressIncludeMimeType);
        Stream.of("HEAD", "GET", "POST", "PUT", "PATCH", "DELETE").forEach(config::compressIncludeMethod);

        CompressionHandler handler = new CompressionHandler();
        handler.putCompression(new GzipCompression());
        handler.putConfiguration("/", config.build());
        return handler;
    }

    @Override
    public void start() throws Exception {
        server.start();

        startHandlers();
    }

    @Override
    public void stop() throws Exception {
        server.stop();
    }

    @Override
    public boolean hasStarted() {
        return !webAppContext.isFailed() && webAppContext.getUnavailableException() == null;
    }

    @Override
    public void setSessionConfig() {
        SessionHandler sessionHandler = webAppContext.getSessionHandler();
        sessionHandler.setHttpOnly(true);
        sessionHandler.setSameSite(HttpCookie.SameSite.LAX);
        sessionHandler.setSecureCookies(systemEnvironment.isSessionCookieSecure());
        sessionHandler.setMaxCookieAge(systemEnvironment.sessionCookieMaxAgeInSeconds());
        sessionHandler.setMaxInactiveInterval(systemEnvironment.sessionTimeoutInSeconds());
    }

    @Override
    public void setInitParameter(String name, String value) {
        webAppContext.setInitParameter(name, value);
    }

    @Override
    public Throwable getUnavailableException() {
        return webAppContext.getUnavailableException();
    }

    /**
     * Deploys the contexts one at a time after the server has started listening, so the loading page can respond (with a
     * 503) while the (slow to start) web app is starting. Failures to start are reported by {@link #hasStarted()}.
     */
    void startHandlers() throws Exception {
        deploy(rootHandler());
        deploy(webAppContext);

        // Assets are served from the war as extracted by the web app when it starts, so can only be set up afterwards
        if (!systemEnvironment.isDevMode() && hasStarted()) {
            AssetsContextHandler assetsContextHandler = new AssetsContextHandler(systemEnvironment);
            assetsContextHandler.init(webAppContext);
            deploy(assetsContextHandler);
        }
    }

    private void deploy(ContextHandler context) throws Exception {
        ContextHandler.CoreContextHandler coreContext = context.getCoreContextHandler();
        contexts.addHandler(coreContext);
        // Handlers added to an already started collection are not started or managed by it automatically
        contexts.manage(coreContext);
        // The web app does not throw if it fails to start, but marks itself unavailable, as reported by hasStarted()
        coreContext.start();
    }

    private MBeanContainer mbeans() {
        MBeanServer platformMBeanServer = ManagementFactory.getPlatformMBeanServer();
        return new MBeanContainer(platformMBeanServer);
    }

    private ContextHandler rootHandler() {
        return new GoServerLoadingIndicationHandler(webAppContext, systemEnvironment);
    }

    private Connector plainConnector() {
        return new GoPlainSocketConnector(this, systemEnvironment).getConnector();
    }

    private void performCustomConfiguration() throws Exception {
        File jettyConfig = systemEnvironment.getJettyConfigFile();
        if (jettyConfig.exists()) {
            replaceJettyXmlIfItBelongsToADifferentVersion(jettyConfig);
            LOG.info("Configuring Jetty using {}", jettyConfig.getAbsolutePath());
            XmlConfiguration configuration = new XmlConfiguration(new PathResourceFactory().newResource(jettyConfig.toPath()));
            configuration.configure(server);
        } else {
            String message = String.format(
                "No custom jetty configuration (%s) found, using defaults.",
                jettyConfig.getAbsolutePath());
            LOG.info(message);
        }
    }

    protected void replaceJettyXmlIfItBelongsToADifferentVersion(File jettyConfig) throws IOException {
        if (Files.readString(jettyConfig.toPath(), UTF_8).contains(JETTY_CONFIG_VERSION)) {
            return;
        }
        replaceFileWithPackagedOne(jettyConfig);
    }

    private void replaceFileWithPackagedOne(File jettyConfig) {
        try (InputStream inputStream = Objects.requireNonNull(getClass().getResourceAsStream(JETTY_XML_LOCATION_IN_JAR + "/" + jettyConfig.getName()))) {
            Files.copy(inputStream, systemEnvironment.getJettyConfigFile().toPath(), REPLACE_EXISTING);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    private String getWarFile() {
        return systemEnvironment.getCruiseWar();
    }

    private WebAppContext createWebAppContext() {
        WebAppContext context = new WebAppContext();
        context.setDefaultsDescriptor(GoWebXmlConfiguration.configuration(getWarFile()));

        context.setConfigurationClasses(new String[]{
            WebInfConfiguration.class.getCanonicalName(),
            WebXmlConfiguration.class.getCanonicalName(),
            WebAppConfiguration.class.getCanonicalName(),
            JettyWebSocketConfiguration.class.getCanonicalName()
        });
        context.addServletContainerInitializer(new JettyWebSocketServletContainerInitializer());
        context.setContextPath(WEBAPP_CONTEXT_PATH);

        // delegate all logging to parent classloader to avoid initialization of loggers in multiple classloaders
        context.addSystemClassMatcher(new ClassMatcher(
                "org.slf4j.",
                "org.apache.commons.logging."
            )
        );

        context.setWar(getWarFile());
        context.setParentLoaderPriority(systemEnvironment.getParentLoaderPriority());
        return context;
    }

    public Server getServer() {
        return server;
    }
}
