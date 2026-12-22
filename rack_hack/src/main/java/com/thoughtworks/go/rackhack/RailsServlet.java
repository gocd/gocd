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

import org.jruby.rack.RackServlet;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * Serves requests forwarded to /rails/* (see urlrewrite.xml) using jruby-rack, as if they were for their original path.
 */
public class RailsServlet extends RackServlet {

    @Override
    public void service(HttpServletRequest request, HttpServletResponse response) throws ServletException, IOException {
        super.service(new OriginalPathRequest(request), response);
    }

    /**
     * Presents the request to Rails with its original path, before it was forwarded to /rails.
     */
    static class OriginalPathRequest extends HttpServletRequestWrapper {
        private final String requestURI;

        OriginalPathRequest(HttpServletRequest request) {
            super(request);
            this.requestURI = request.getRequestURI().replaceFirst("^/go/rails/", "/go/");
        }

        @Override
        public String getRequestURI() {
            return requestURI;
        }

        @Override
        public StringBuffer getRequestURL() {
            StringBuffer url = super.getRequestURL();
            return url.replace(url.length() - super.getRequestURI().length(), url.length(), requestURI);
        }
    }
}
