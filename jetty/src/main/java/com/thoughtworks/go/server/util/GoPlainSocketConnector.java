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

import com.thoughtworks.go.server.JettyServer;
import com.thoughtworks.go.util.SystemEnvironment;
import org.eclipse.jetty.http.HttpFields;
import org.eclipse.jetty.server.*;

import java.util.Objects;

import static com.thoughtworks.go.server.AppServer.REQUEST_ATTRIBUTE_REMOTE_ADDRESS_FORWARDED;

public class GoPlainSocketConnector implements GoSocketConnector {
    private final Connector httpConnector;
    private final SystemEnvironment systemEnvironment;

    public GoPlainSocketConnector(JettyServer server, SystemEnvironment systemEnvironment) {
        this.systemEnvironment = systemEnvironment;
        httpConnector = plainConnector(server);
    }

    private Connector plainConnector(JettyServer server) {
        HttpConfiguration httpConfig = new HttpConfiguration();
        httpConfig.setOutputBufferSize(systemEnvironment.get(SystemEnvironment.RESPONSE_BUFFER_SIZE));
        httpConfig.setSendServerVersion(false);
        httpConfig.addCustomizer(new DenylistedHeadersCustomizer());
        httpConfig.addCustomizer(new MarkingForwardedRequestCustomizer());

        ServerConnector httpConnector = new ServerConnector(server.getServer(), new HttpConnectionFactory(httpConfig));
        httpConnector.setHost(systemEnvironment.getListenHost());
        httpConnector.setPort(systemEnvironment.getServerPort());
        httpConnector.setIdleTimeout(systemEnvironment.get(SystemEnvironment.GO_SERVER_CONNECTION_IDLE_TIMEOUT_IN_MILLIS));
        return httpConnector;
    }

    @Override
    public Connector getConnector() {
        return httpConnector;
    }

    /**
     * Marks requests whose remote address was taken from forwarding headers, so they can be distinguished from requests
     * where it is the address of the connection.
     */
    static class MarkingForwardedRequestCustomizer extends ForwardedRequestCustomizer {
        @Override
        public Request customize(Request request, HttpFields.Mutable responseHeaders) {
            Request customized = super.customize(request, responseHeaders);
            if (!Objects.equals(request.getConnectionMetaData().getRemoteSocketAddress(), customized.getConnectionMetaData().getRemoteSocketAddress())) {
                customized.setAttribute(REQUEST_ATTRIBUTE_REMOTE_ADDRESS_FORWARDED, Boolean.TRUE);
            }
            return customized;
        }
    }
}
