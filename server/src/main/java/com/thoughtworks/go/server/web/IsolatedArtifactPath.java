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
package com.thoughtworks.go.server.web;

import org.springframework.util.AntPathMatcher;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UrlPathHelper;

import javax.servlet.http.HttpServletRequest;
import java.util.Optional;

/**
 * Path used to view an artifact using a token. The artifact's path is always kept URL encoded, exactly as requested.
 */
public record IsolatedArtifactPath(String token, String artifactPathUrlSafe) {
    private static final String TEMPLATE = "/isolated/{token}/files/";
    public static final String PATTERN = TEMPLATE + "**";

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();
    private static final UrlPathHelper URL_SAFE_PATH_HELPER = urlSafePathHelper();

    public static Optional<IsolatedArtifactPath> from(HttpServletRequest request) {
        String pathUrlSafe = URL_SAFE_PATH_HELPER.getPathWithinApplication(request);
        return PATH_MATCHER.match(PATTERN, pathUrlSafe)
            ? Optional.of(new IsolatedArtifactPath(
                PATH_MATCHER.extractUriTemplateVariables(PATTERN, pathUrlSafe).get("token"),
                PATH_MATCHER.extractPathWithinPattern(PATTERN, pathUrlSafe)))
            : Optional.empty();
    }

    String toPathUrlSafe() {
        return UriComponentsBuilder.fromPath(TEMPLATE).buildAndExpand(token).toUriString() + artifactPathUrlSafe;
    }

    private static UrlPathHelper urlSafePathHelper() {
        UrlPathHelper helper = new UrlPathHelper();
        helper.setUrlDecode(false);
        return helper;
    }
}
