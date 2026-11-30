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

import com.thoughtworks.go.util.SubprocessLogger;
import com.thoughtworks.go.util.SystemEnvironment;
import com.thoughtworks.go.util.validators.*;
import org.jetbrains.annotations.TestOnly;
import org.jetbrains.annotations.VisibleForTesting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class GoServer {
    private static final Logger LOG = LoggerFactory.getLogger(GoServer.class);

    private final SystemEnvironment systemEnvironment;
    private volatile AppServer server;
    protected SubprocessLogger subprocessLogger;

    public GoServer() {
        this(new SystemEnvironment());
    }

    protected GoServer(SystemEnvironment systemEnvironment) {
        this.systemEnvironment = systemEnvironment;
        subprocessLogger = new SubprocessLogger();
    }

    @TestOnly
    public void go() throws Exception {
        go(() -> {});
    }

    public void go(Runnable onShutdown) throws Exception {
        Validation validation = validate();
        if (validation.isSuccessful()) {
            startServer(onShutdown);
        } else {
            validation.logErrors();
        }
    }

    public void startServer(Runnable onShutdown) throws Exception {
        registerShutdownHook(new Thread(() -> stopOnJvmShutdown(onShutdown), "gocd-server-shutdown"));
        startServer();
    }

    protected void startServer() throws Exception {
        LOG.info("GoCD server starting...");
        server = configureServer();
        server.start();
        if (!server.hasStarted()) {
            Throwable exceptionAtServerStart = server.getUnavailableException();
            server.stop();
            LOG.error("ERROR: Failed to start GoCD server.", exceptionAtServerStart);
            throw new RuntimeException("Failed to start GoCD server.", exceptionAtServerStart);
        }
        LOG.info("GoCD server started successfully.");
    }

    AppServer configureServer() throws Exception {
        Constructor<?> constructor = Class.forName(systemEnvironment.get(SystemEnvironment.APP_SERVER)).getConstructor(SystemEnvironment.class);
        AppServer server = (AppServer) constructor.newInstance(systemEnvironment);
        server.configure();
        logMessageIfUsingAddons();
        server.setSessionConfig();
        return server;
    }

    private void logMessageIfUsingAddons() {
        File addonsPath = new File(systemEnvironment.get(SystemEnvironment.ADDONS_PATH));
        if (addonsPath.exists() && addonsPath.canRead()) {
            if (Objects.requireNonNull(addonsPath.list()).length > 0) {
                LOG.info("Looks like you are using GoCD addons: '{}'. Support for GoCD addons was removed in GoCD 20.6.0." +
                        "You no longer need a separate addon, the functionality supported by the addons is now part of GoCD core.", (Object) addonsPath.list());
            }
        }
    }

    Validation validate() {
        Validation validation = new Validation();
        for (Validator validator : validators()) {
            validator.validate(validation);
        }
        return validation;
    }

    List<Validator> validators() {
        List<Validator> validators = new ArrayList<>();
        validators.add(new ServerPortValidator(systemEnvironment.getServerPort()));
        validators.add(FileValidator.defaultFile("cruise.war"));
        validators.add(FileValidator.configFile("cruise-config.xml", systemEnvironment));
        validators.add(FileValidator.configFileAlwaysOverwrite("cruise-config.xsd", systemEnvironment));
        validators.add(FileValidator.configFile("jetty.xml", systemEnvironment));
        validators.add(new JettyWorkDirValidator());
        return validators;
    }

    @VisibleForTesting
    void stop() throws Exception {
        server.stop();
    }

    /**
     * JVM shutdown hooks run concurrently, so logging is stopped from the same hook as the server, only once the server
     * (and everything within it) has finished stopping and logging about it.
     */
    @VisibleForTesting
    void stopOnJvmShutdown(Runnable afterShutdown) {
        try {
            stopServerQuietly();
            subprocessLogger.logSubprocesses("Following processes were alive at shutdown: ");
        } finally {
            afterShutdown.run();
        }
    }

    private void stopServerQuietly() {
        try {
            if (server != null) {
                LOG.info("GoCD server stopping...");
                server.stop();
                LOG.info("GoCD server stopped.");
            }
        } catch (Exception e) {
            LOG.error("Error while stopping GoCD server.", e);
        }
    }

    @VisibleForTesting
    protected void registerShutdownHook(Thread hook) {
        Runtime.getRuntime().addShutdownHook(hook);
    }
}
