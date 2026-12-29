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
package com.thoughtworks.go.server.newsecurity.utils;

import com.thoughtworks.go.server.domain.Username;
import com.thoughtworks.go.server.newsecurity.models.AnonymousCredential;
import com.thoughtworks.go.server.newsecurity.models.AuthenticationToken;
import com.thoughtworks.go.server.security.userdetail.GoUserPrincipal;
import com.thoughtworks.go.util.Clock;
import com.thoughtworks.go.util.SystemEnvironment;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.web.PortResolver;
import org.springframework.security.web.PortResolverImpl;
import org.springframework.security.web.savedrequest.DefaultSavedRequest;
import org.springframework.security.web.savedrequest.SavedRequest;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import static com.thoughtworks.go.domain.PersistentObject.NOT_PERSISTED;
import static com.thoughtworks.go.server.security.SessionAuthority.ROLE_ANONYMOUS;

public class SessionUtils {
    public static final String AUTHENTICATION_TOKEN = "GOCD_SECURITY_AUTHENTICATION_TOKEN";
    public static final String CURRENT_USER_ID = "GOCD_SECURITY_CURRENT_USER_ID";

    private static final Logger LOGGER = LoggerFactory.getLogger(SessionUtils.class);
    private static final String AUTHENTICATION_ERROR = "GOCD_SECURITY_AUTHENTICATION_ERROR";
    private static final String PLUGIN_AUTH_CONTEXT = "GOCD_PLUGIN_AUTH_CONTEXT";
    private static final String SAVED_REQUEST = "GOCD_SECURITY_SAVED_REQUEST";
    private static final PortResolver PORT_RESOLVER = new PortResolverImpl();

    private static final ThreadLocal<GoUserPrincipal> USERS = ThreadLocal.withInitial(() -> new GoUserPrincipal("anonymous", "anonymous", ROLE_ANONYMOUS.asAuthority()));

    public static void setAuthenticationTokenWithoutRecreatingSession(AuthenticationToken<?> authenticationToken,
                                                                      HttpServletRequest request) {
        LOGGER.debug("Setting authentication on existing session.");
        request.getSession().setAttribute(AUTHENTICATION_TOKEN, authenticationToken);
    }

    public static void setAuthenticationTokenAfterRecreatingSession(AuthenticationToken<?> authenticationToken,
                                                                    HttpServletRequest request) {
        recreateSessionWithoutCopyingOverSessionState(request);
        LOGGER.debug("Setting authentication on new session.");
        request.getSession().setAttribute(AUTHENTICATION_TOKEN, authenticationToken);
    }

    public static AuthenticationToken<?> getAuthenticationToken(HttpServletRequest request) {
        return (AuthenticationToken<?>) request.getSession().getAttribute(AUTHENTICATION_TOKEN);
    }

    public static boolean hasAuthenticationToken(HttpServletRequest request) {
        return getAuthenticationToken(request) != null;
    }

    public static boolean isAnonymousAuthenticationToken(HttpServletRequest request) {
        return getAuthenticationToken(request).getCredentials() instanceof AnonymousCredential;
    }

    public static SavedRequest savedRequest(HttpServletRequest request) {
        return (SavedRequest) request.getSession().getAttribute(SAVED_REQUEST);
    }

    public static void saveRequest(HttpServletRequest request, SavedRequest savedRequest) {
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Saving request {}", request.getRequestURI());
        }
        request.getSession().setAttribute(SAVED_REQUEST, savedRequest);
    }

    public static void saveRequest(HttpServletRequest request) {
        saveRequest(request, new DefaultSavedRequest(request, PORT_RESOLVER));
    }

    public static void recreateSessionWithoutCopyingOverSessionState(HttpServletRequest request) {
        LOGGER.debug("Creating new session.");
        request.getSession().invalidate();
        request.getSession();
    }

    public static void redirectToLoginPage(HttpServletRequest request, HttpServletResponse response, String errorMessage) throws IOException {
        SavedRequest savedRequest = SessionUtils.savedRequest(request);
        SessionUtils.recreateSessionWithoutCopyingOverSessionState(request);

        SessionUtils.saveRequest(request, savedRequest);
        SessionUtils.setAuthenticationError(errorMessage, request);
        response.sendRedirect("/go/auth/login");
    }

    public static void setAuthenticationError(String message, HttpServletRequest request) {
        request.getSession().setAttribute(AUTHENTICATION_ERROR, message);
    }

    public static void removeAuthenticationError(HttpServletRequest request) {
        request.getSession().removeAttribute(AUTHENTICATION_ERROR);
    }

    public static String getAuthenticationError(HttpServletRequest request) {
        return (String) request.getSession().getAttribute(AUTHENTICATION_ERROR);
    }

    public static void setPluginAuthSessionContext(HttpServletRequest request, String pluginId, Map<String, String> context) {
        request.getSession().setAttribute(PLUGIN_AUTH_CONTEXT + ":" + pluginId, context);
    }

    public static void removePluginAuthSessionContext(HttpServletRequest request, String pluginId) {
        request.getSession().removeAttribute(PLUGIN_AUTH_CONTEXT + ":" + pluginId);
    }

    public static Map<String, String> getPluginAuthSessionContext(HttpServletRequest request, String pluginId) {
        return Optional.ofNullable(request.getSession().getAttribute(PLUGIN_AUTH_CONTEXT + ":" + pluginId))
            .filter(Map.class::isInstance)
            .map(rawMap -> (Map<?, ?>) rawMap)
            .map(rawMap -> rawMap.entrySet().stream()
                .filter(entry -> entry.getKey() instanceof String && entry.getValue() instanceof String)
                .map(entry -> Map.entry((String) entry.getKey(), (String) entry.getValue()))
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue))
            ).orElse(Map.of());
    }

    public static boolean isAuthenticated(HttpServletRequest request,
                                          Clock clock,
                                          SystemEnvironment systemEnvironment) {
        final boolean isAuthenticated = hasAuthenticationToken(request) && getAuthenticationToken(request).isAuthenticated(clock, systemEnvironment);
        LOGGER.debug("Checking request is authenticated: {}", isAuthenticated);
        return isAuthenticated;
    }

    public static Long getUserId(HttpServletRequest request) {
        return (Long) request.getSession().getAttribute(CURRENT_USER_ID);
    }

    public static void setUserId(HttpServletRequest request, long id) {
        if (id == NOT_PERSISTED) {
            LOGGER.debug("Unsetting current user id from session {}", id);
            request.getSession().removeAttribute(CURRENT_USER_ID);
        } else {
            LOGGER.debug("Setting current user id into session {}", id);
            request.getSession().setAttribute(CURRENT_USER_ID, id);
        }
    }

    public static GoUserPrincipal getCurrentUser() {
        return USERS.get();
    }

    public static void setCurrentUser(GoUserPrincipal user) {
        if (user == null) {
            throw new IllegalArgumentException("Use unsetCurrentUser instead");
        }
        if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("Setting user {} into thread local", user.getUsername());
        }
        USERS.set(user);
    }

    public static void unsetCurrentUser() {
        LOGGER.debug("Unsetting current user from thread local");
        USERS.remove();
    }

    public static Username currentUsername() {
        return getCurrentUser().asUsernameObject();
    }

    public static @NotNull String sessionIdMonitorFor(HttpServletRequest request) {
        return request.getSession(false).getId().intern();
    }
}
