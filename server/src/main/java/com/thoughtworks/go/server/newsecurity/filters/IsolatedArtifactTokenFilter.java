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
package com.thoughtworks.go.server.newsecurity.filters;

import com.thoughtworks.go.server.newsecurity.utils.SessionUtils;
import com.thoughtworks.go.server.security.IsolatedArtifactTokens;
import com.thoughtworks.go.server.security.IsolatedArtifactsAuthority;
import com.thoughtworks.go.server.security.userdetail.GoUserPrincipal;
import com.thoughtworks.go.server.service.UserService;
import com.thoughtworks.go.server.web.ArtifactIsolation;
import com.thoughtworks.go.server.web.IsolatedArtifactPath;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UriComponentsBuilder;

import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Optional;

/**
 * Authenticates requests for artifacts using a token within the path, so that it is retained by relative links.
 * Never creates or alters sessions, as that would allow a token to be exchanged for the user's full access.
 */
@Component
public class IsolatedArtifactTokenFilter extends OncePerRequestFilter {
    private static final Logger LOGGER = LoggerFactory.getLogger(IsolatedArtifactTokenFilter.class);

    private final IsolatedArtifactTokens tokens;
    private final UserService userService;

    @Autowired
    public IsolatedArtifactTokenFilter(IsolatedArtifactTokens tokens, UserService userService) {
        this.tokens = tokens;
        this.userService = userService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        Optional<IsolatedArtifactPath> path = IsolatedArtifactPath.from(request);
        if (path.isEmpty()) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        Optional<GoUserPrincipal> user = findUserAllowedToView(path.get());
        if (user.isEmpty()) {
            handleInvalidToken(request, response, path.get().artifactPathUrlSafe());
        } else {
            try {
                SessionUtils.setCurrentUser(user.get());
                chain.doFilter(request, response);
            } finally {
                SessionUtils.unsetCurrentUser();
            }
        }
    }

    private Optional<GoUserPrincipal> findUserAllowedToView(IsolatedArtifactPath path) {
        return tokens.findUser(path.token())
            .filter(this::isAnonymousOrEnabled)
            .filter(user -> IsolatedArtifactsAuthority.of(user).filter(authority -> authority.allows(path.artifactPathUrlSafe())).isPresent());
    }

    private boolean isAnonymousOrEnabled(GoUserPrincipal principal) {
        return principal.isAnonymous() || userService.isExistingAndEnabled(principal.getUsername());
    }

    /**
     * Users opening links are sent to the same artifact without the token, to view it as themselves after logging in if necessary
     */
    private static void handleInvalidToken(HttpServletRequest request, HttpServletResponse response, String artifactPathUrlSafe) throws IOException {
        LOGGER.debug("Token is invalid, expired, or cannot be used to view artifact '{}'.", artifactPathUrlSafe);
        if (ArtifactIsolation.OPENED_IN_BROWSER.matches(request)) {
            response.sendRedirect(UriComponentsBuilder.fromPath(request.getContextPath() + "/files/" + artifactPathUrlSafe)
                .query(request.getQueryString())
                .build().toUriString());
        } else {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
        }
    }
}
