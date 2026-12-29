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

import com.thoughtworks.go.domain.JobIdentifier;
import com.thoughtworks.go.server.newsecurity.utils.SessionUtils;
import com.thoughtworks.go.server.security.IsolatedArtifactTokens;
import com.thoughtworks.go.server.security.IsolatedArtifactsAuthority;
import com.thoughtworks.go.server.security.userdetail.GoUserPrincipal;
import com.thoughtworks.go.util.SystemEnvironment;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.web.util.matcher.MediaTypeRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.stereotype.Component;
import org.springframework.web.accept.HeaderContentNegotiationStrategy;
import org.springframework.web.util.UriComponentsBuilder;

import javax.servlet.RequestDispatcher;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Set;

/**
 * Artifacts are not trusted content, so browsers are told to treat them as if from a different site to GoCD. This allows
 * their scripts to run, but without access to GoCD on behalf of the user viewing them.
 */
@Component
public class ArtifactIsolation {
    private static final RequestMatcher ACCEPTS_HTML_EXPLICITLY = acceptsHtmlExplicitly();

    /**
     * Matches users opening links or frames, as opposed to API clients or scripts, stylesheets etc being loaded by a page.
     */
    public static final RequestMatcher OPENED_IN_BROWSER = request ->
        request.getHeader(HttpHeaders.AUTHORIZATION) == null && ACCEPTS_HTML_EXPLICITLY.matches(request);

    // allow-same-origin must never be added, as it would allow artifacts to act as the user viewing them
    private static final String CONTENT_SECURITY_POLICY_SANDBOX = String.join(" ", List.of(
        "sandbox",
        "allow-scripts",                          // most reports need scripts to display or filter their content
        "allow-forms",                            // search and filter controls within reports
        "allow-modals",                           // alert(), confirm() and print()
        "allow-downloads",                        // links to other artifacts, and content exported by reports
        "allow-popups",                           // links which open in a new tab
        "allow-popups-to-escape-sandbox",         // so that other sites opened in a new tab work normally
        "allow-top-navigation-by-user-activation" // links which replace the entire page when clicked, e.g. to escape frames
    ));

    private static final List<MediaType> TYPES_WHICH_CAN_LOAD_OTHER_ARTIFACTS = List.of(
        MediaType.TEXT_HTML,
        MediaType.APPLICATION_XHTML_XML,
        MediaType.valueOf("image/svg+xml")
    );

    // Never run scripts, so are left accessible to the job details page, which sizes tabs to fit their content
    private static final List<MediaType> TYPES_SAFE_WITHOUT_SANDBOX = List.of(
        MediaType.TEXT_PLAIN,
        MediaType.APPLICATION_JSON
    );

    private final IsolatedArtifactTokens tokens;
    private final SystemEnvironment systemEnvironment;

    @Autowired
    public ArtifactIsolation(IsolatedArtifactTokens tokens, SystemEnvironment systemEnvironment) {
        this.tokens = tokens;
        this.systemEnvironment = systemEnvironment;
    }

    enum Result {
        SEND_UNCHANGED, SEND_ISOLATED_PAGE, REDIRECTED
    }

    Result isolate(HttpServletRequest request, HttpServletResponse response, JobIdentifier job, MediaType type) throws IOException {
        GoUserPrincipal user = SessionUtils.getCurrentUser();
        boolean alreadyIsolated = IsolatedArtifactsAuthority.of(user).isPresent();
        if (!systemEnvironment.get(SystemEnvironment.ARTIFACT_ISOLATION_ENABLED) && !alreadyIsolated) {
            return Result.SEND_UNCHANGED;
        }
        if (!alreadyIsolated && isAnyOf(TYPES_SAFE_WITHOUT_SANDBOX, type)) {
            return Result.SEND_UNCHANGED;
        }

        response.setHeader("Content-Security-Policy", CONTENT_SECURITY_POLICY_SANDBOX);
        // Browsers refuse to navigate to sandboxed documents with any other policy
        response.setHeader("Cross-Origin-Opener-Policy", "unsafe-none");

        if (alreadyIsolated) {
            return MediaType.TEXT_HTML.includes(type) ? Result.SEND_ISOLATED_PAGE : Result.SEND_UNCHANGED;
        }

        if (OPENED_IN_BROWSER.matches(request) && isAnyOf(TYPES_WHICH_CAN_LOAD_OTHER_ARTIFACTS, type)) {
            response.sendRedirect(isolatedLocation(request, job, tokens.issue(request.getSession().getId(), user, job)));
            return Result.REDIRECTED;
        }
        return Result.SEND_UNCHANGED;
    }

    private static boolean isAnyOf(List<MediaType> types, MediaType type) {
        return types.stream().anyMatch(t -> t.includes(type));
    }

    private static String isolatedLocation(HttpServletRequest request, JobIdentifier job, String token) {
        IsolatedArtifactPath path = new IsolatedArtifactPath(token, job.artifactLocatorUrlSafe(request.getParameter("filePath")));
        return UriComponentsBuilder.fromPath(request.getContextPath() + path.toPathUrlSafe())
            .query((String) request.getAttribute(RequestDispatcher.FORWARD_QUERY_STRING))
            .build().toUriString();
    }

    private static RequestMatcher acceptsHtmlExplicitly() {
        MediaTypeRequestMatcher matcher = new MediaTypeRequestMatcher(new HeaderContentNegotiationStrategy(), MediaType.TEXT_HTML);
        matcher.setIgnoredMediaTypes(Set.of(MediaType.ALL));
        return matcher;
    }
}
