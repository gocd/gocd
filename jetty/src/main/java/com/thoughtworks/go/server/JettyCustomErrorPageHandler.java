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

import org.eclipse.jetty.ee8.servlet.ErrorPageErrorHandler;
import org.eclipse.jetty.http.HttpStatus;
import org.eclipse.jetty.server.Request;
import org.eclipse.jetty.server.handler.ErrorHandler;
import org.eclipse.jetty.util.StringUtil;

import javax.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.InputStream;
import java.io.Writer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import static java.lang.String.valueOf;

/**
 * Renders GoCD's error page for errors within the web app context.
 *
 * @see ServerLevel for errors outside any context
 */
public class JettyCustomErrorPageHandler extends ErrorPageErrorHandler {

    private final String fileContents;

    public JettyCustomErrorPageHandler() throws IOException {
        fileContents = loadErrorPage();
    }

    @Override
    protected void writeErrorPage(HttpServletRequest request, Writer writer, int code, String message, boolean showStacks) throws IOException {
        writer.write(renderErrorPage(fileContents, code));
    }

    private static String loadErrorPage() throws IOException {
        try (InputStream in = Objects.requireNonNull(JettyCustomErrorPageHandler.class.getResourceAsStream("/error.html"))) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String renderErrorPage(String fileContents, int code) {
        return fileContents
            .replace("{{status_code}}", valueOf(code))
            .replace("{{error_message}}", StringUtil.sanitizeXmlString(HttpStatus.getMessage(code)));
    }

    /**
     * Renders GoCD's error page for errors outside any context, such as requests Jetty rejects before they reach one
     * (e.g. a bad URI). Jetty 12 servers only use a core {@link org.eclipse.jetty.server.Request.Handler} for this.
     */
    public static class ServerLevel extends ErrorHandler {
        private final String fileContents;

        public ServerLevel() throws IOException {
            fileContents = loadErrorPage();
        }

        @Override
        protected void writeErrorHtml(Request request, Writer writer, Charset charset, int code, String message, Throwable cause, boolean showStacks) throws IOException {
            writer.write(renderErrorPage(fileContents, code));
        }
    }
}
