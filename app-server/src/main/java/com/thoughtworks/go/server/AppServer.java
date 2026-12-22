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

public abstract class AppServer {
    /**
     * Request attribute set when the request's remote address was taken from proxy forwarding headers, rather than
     * the connection.
     */
    public static final String REQUEST_ATTRIBUTE_REMOTE_ADDRESS_FORWARDED = "com.thoughtworks.go.server.remoteAddressForwarded";

    protected SystemEnvironment systemEnvironment;

    public AppServer(SystemEnvironment systemEnvironment) {
        this.systemEnvironment = systemEnvironment;
    }

    abstract void setSessionConfig();

    abstract void setInitParameter(String name, String value);

    abstract Throwable getUnavailableException();

    abstract void configure() throws Exception;

    abstract void start() throws Exception;

    abstract void stop() throws Exception;

    public abstract boolean hasStarted();
}
