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
import com.thoughtworks.go.util.validators.Validation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import uk.org.webcompere.systemstubs.jupiter.SystemStub;
import uk.org.webcompere.systemstubs.jupiter.SystemStubsExtension;
import uk.org.webcompere.systemstubs.properties.SystemProperties;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.*;

@ExtendWith(SystemStubsExtension.class)
public class GoServerTest {

    @SystemStub
    SystemProperties systemProperties;

    @BeforeEach
    public void setUp() {
        SystemEnvironment systemEnvironment = new SystemEnvironment();
        systemEnvironment.set(SystemEnvironment.APP_SERVER, AppServerStub.class.getCanonicalName());
    }

    @Test
    public void shouldValidateOnServerStartup() throws Exception {

        final SystemEnvironment systemEnvironment = mock(SystemEnvironment.class);
        StubGoServer goServer = new StubGoServer(systemEnvironment, Validation.SUCCESS);
        goServer.subprocessLogger = mock(SubprocessLogger.class);
        final File tmpFile = Files.createTempFile("keystore", ".tmp").toFile();
        tmpFile.deleteOnExit();


        when(systemEnvironment.getServerPort()).thenReturn(9153);
        goServer.go();
        assertThat(goServer.wasStarted()).isEqualTo(Boolean.TRUE);
    }

    @Test
    public void shouldRegisterShutdownHookOnStartup() throws Exception {
        StubGoServer goServer = new StubGoServer(mock(SystemEnvironment.class), Validation.SUCCESS);
        goServer.subprocessLogger = mock(SubprocessLogger.class);

        goServer.go();

        assertThat(goServer.shutdownHooks).singleElement().satisfies(hook -> assertThat(hook.getName()).isEqualTo("gocd-server-shutdown"));
    }

    @Test
    public void shouldStopServerAndLogSubprocessesBeforeRunningShutdownCallbackOnJvmShutdown() throws Exception {
        List<String> events = new ArrayList<>();
        AppServer appServer = mock(AppServer.class);
        when(appServer.hasStarted()).thenReturn(true);
        doAnswer(invocation -> events.add("server stopped")).when(appServer).stop();
        ShutdownHookCapturingGoServer goServer = new ShutdownHookCapturingGoServer(appServer);
        doAnswer(invocation -> events.add("subprocesses logged")).when(goServer.subprocessLogger).logSubprocesses("Following processes were alive at shutdown: ");
        goServer.go(() -> events.add("shutdown callback"));

        goServer.runShutdownHook();

        assertThat(events).containsExactly("server stopped", "subprocesses logged", "shutdown callback");
        verify(goServer.subprocessLogger, never()).registerAsExitHook(any());
    }

    @Test
    public void shouldStillRunShutdownCallbackIfServerFailsToStopOnJvmShutdown() throws Exception {
        List<String> events = new ArrayList<>();
        AppServer appServer = mock(AppServer.class);
        when(appServer.hasStarted()).thenReturn(true);
        doThrow(new RuntimeException("boom")).when(appServer).stop();
        ShutdownHookCapturingGoServer goServer = new ShutdownHookCapturingGoServer(appServer);
        goServer.go(() -> events.add("shutdown callback"));

        goServer.runShutdownHook();

        assertThat(events).containsExactly("shutdown callback");
        verify(goServer.subprocessLogger).logSubprocesses("Following processes were alive at shutdown: ");
    }

    @Test
    public void shouldStillRunShutdownCallbackOnJvmShutdownIfServerFailedToBeCreated() {
        List<String> events = new ArrayList<>();
        ShutdownHookCapturingGoServer goServer = new ShutdownHookCapturingGoServer(null);
        assertThatThrownBy(() -> goServer.go(() -> events.add("shutdown callback"))).hasMessage("Failed to configure server");

        goServer.runShutdownHook();

        assertThat(events).containsExactly("shutdown callback");
    }

    @Test
    public void shouldRegisterShutdownHookWhenStartingServerWithoutValidation() throws Exception {
        List<String> events = new ArrayList<>();
        AppServer appServer = mock(AppServer.class);
        when(appServer.hasStarted()).thenReturn(true);
        doAnswer(invocation -> events.add("server stopped")).when(appServer).stop();
        ShutdownHookCapturingGoServer goServer = new ShutdownHookCapturingGoServer(appServer);
        goServer.startServer(() -> events.add("shutdown callback"));

        goServer.runShutdownHook();

        assertThat(events).containsExactly("server stopped", "shutdown callback");
    }

    @Test
    public void shouldCreateASubprocessLoggerInConstructor() {
        GoServer goServer = new GoServer();
        assertThat(goServer.subprocessLogger).isNotNull();
    }

    @Test
    public void shouldNotStartServerIfValidationFails() throws Exception {
        final SystemEnvironment systemEnvironment = mock(SystemEnvironment.class);
        Validation validation = new Validation().addError(new Exception("Server Port occupied"));
        StubGoServer goServer = new StubGoServer(systemEnvironment, validation);

        goServer.go();
        assertThat(goServer.wasStarted()).isFalse();
    }

    @Test
    public void shouldStartAppServer() throws Exception {
        SystemEnvironment systemEnvironment = new SystemEnvironment();
        systemEnvironment.set(SystemEnvironment.APP_SERVER, AppServerStub.class.getCanonicalName());
        GoServer goServer = new GoServer();

        goServer.startServer();
        AppServer appServer = com.thoughtworks.go.util.ReflectionUtil.getField(goServer, "server");
        assertThat(appServer instanceof AppServerStub).isEqualTo(Boolean.TRUE);
        AppServerStub appServerStub = (AppServerStub) appServer;

        assertThat(appServerStub.calls.get("setSessionCookieConfig")).isEqualTo("something");
        assertThat(appServerStub.calls.get("hasStarted")).isEqualTo(Boolean.TRUE);
        assertThat(appServerStub.calls.get("configure")).isEqualTo(Boolean.TRUE);
        assertThat(appServerStub.calls.get("start")).isEqualTo(Boolean.TRUE);
        assertThat(appServerStub.calls.get("stop")).isNull();

        goServer.stop();
        assertThat(appServerStub.calls.get("stop")).isEqualTo(Boolean.TRUE);
    }

    @Test
    public void shouldStopServerAndThrowExceptionWhenServerFailsToStartWithAnUnhandledException() throws Exception {
        final AppServer server = mock(AppServer.class);
        when(server.hasStarted()).thenReturn(false);
        when(server.getUnavailableException()).thenReturn(new RuntimeException("Some unhandled server startup exception"));

        GoServer goServer = new GoServer() {
            @Override
            AppServer configureServer() {
                return server;
            }
        };
        doNothing().when(server).start();
        doNothing().when(server).stop();

        try {
            goServer.startServer();
            fail("Should have thrown an exception");
        } catch (RuntimeException e) {
            assertThat(e.getMessage()).isEqualTo("Failed to start GoCD server.");
            assertThat(e.getCause().getMessage()).isEqualTo("Some unhandled server startup exception");
        }

        verify(server).start();
        verify(server).getUnavailableException();
        verify(server).stop();
    }

    private static class StubGoServer extends GoServer {
        private final List<Thread> shutdownHooks = new ArrayList<>();
        private boolean wasStarted = false;
        private final Validation validation;

        public StubGoServer(SystemEnvironment systemEnvironment, Validation validation) {
            super(systemEnvironment);
            this.validation = validation;
        }

        @Override
        protected void startServer() {
            wasStarted = true;
        }

        public Boolean wasStarted() {
            return wasStarted;
        }

        @Override
        Validation validate() {
            return validation;
        }

        @Override
        protected void registerShutdownHook(Thread hook) {
            shutdownHooks.add(hook);
        }
    }

    private static class ShutdownHookCapturingGoServer extends GoServer {
        private final AppServer appServer;
        private final List<Thread> shutdownHooks = new ArrayList<>();

        ShutdownHookCapturingGoServer(AppServer appServer) {
            super(mock(SystemEnvironment.class));
            this.appServer = appServer;
            this.subprocessLogger = mock(SubprocessLogger.class);
        }

        @Override
        Validation validate() {
            return Validation.SUCCESS;
        }

        @Override
        AppServer configureServer() {
            if (appServer == null) {
                throw new IllegalStateException("Failed to configure server");
            }
            return appServer;
        }

        @Override
        protected void registerShutdownHook(Thread hook) {
            shutdownHooks.add(hook);
        }

        void runShutdownHook() {
            assertThat(shutdownHooks).hasSize(1);
            shutdownHooks.getFirst().run();
        }
    }

}
