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

import org.eclipse.jetty.http.HttpField;
import org.eclipse.jetty.http.HttpFields;
import org.eclipse.jetty.server.HttpConfiguration;
import org.eclipse.jetty.server.Request;

import java.util.Set;

/**
 * Removes request headers that GoCD does not use, but which frameworks it uses may interpret, e.g. method override
 * headers which would allow Spark to route a request using a different method to that seen by filters.
 */
class DenylistedHeadersCustomizer implements HttpConfiguration.Customizer {
    private static final Set<String> DENYLISTED_HEADERS = Set.of("x-http-method-override", "x-http-method", "x-method-override");

    @Override
    public Request customize(Request request, HttpFields.Mutable responseHeaders) {
        HttpFields original = request.getHeaders();
        if (original.stream().noneMatch(DenylistedHeadersCustomizer::isDenylisted)) {
            return request;
        }

        HttpFields headers = HttpFields.from(original.stream().filter(field -> !isDenylisted(field)).toArray(HttpField[]::new));
        return new Request.Wrapper(request) {
            @Override
            public HttpFields getHeaders() {
                return headers;
            }
        };
    }

    private static boolean isDenylisted(HttpField field) {
        return DENYLISTED_HEADERS.contains(field.getLowerCaseName());
    }
}
