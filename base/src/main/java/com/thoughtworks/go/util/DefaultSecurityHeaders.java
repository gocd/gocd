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
package com.thoughtworks.go.util;

import java.util.Map;

/**
 * Security-related headers added to responses by default, both by the web app and the server while it is starting.
 */
public final class DefaultSecurityHeaders {
    // TODO: Add a Content-Security-Policy, including frame-ancestors to replace X-Frame-Options
    public static final Map<String, String> HEADERS = Map.of(
        "X-Content-Type-Options", "nosniff",
        "X-Frame-Options", "SAMEORIGIN",
        "Referrer-Policy", "strict-origin-when-cross-origin",
        "Cross-Origin-Opener-Policy", "same-origin"
        // Cross-Origin-Resource-Policy would block assets for sandboxed iframes (opaque origins), e.g. stage stats and analytics
    );

    private DefaultSecurityHeaders() {
    }
}
