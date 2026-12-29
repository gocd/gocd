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

import com.thoughtworks.go.server.domain.Username;
import com.thoughtworks.go.server.newsecurity.utils.SessionUtils;
import com.thoughtworks.go.server.security.IsolatedArtifactsAuthority;
import com.thoughtworks.go.server.security.userdetail.GoUserPrincipal;
import com.thoughtworks.go.server.service.SecurityService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.ModelAndView;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static java.net.HttpURLConnection.HTTP_FORBIDDEN;

@Controller
public class SpringRoutePipelineAuthorizationInterceptor implements HandlerInterceptor {
    private final SecurityService securityService;

    @Autowired
    public SpringRoutePipelineAuthorizationInterceptor(SecurityService securityService) {
        this.securityService = securityService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        GoUserPrincipal user = SessionUtils.getCurrentUser();
        if (user.isAgent()) {
            return true;
        }

        boolean allowedIfIsolated = IsolatedArtifactsAuthority.of(user)
            .map(authority -> authority.allows(requestedJobLocator(request), request.getParameter("filePath")))
            .orElse(true);
        if (!allowedIfIsolated) {
            response.sendError(HTTP_FORBIDDEN);
            return false;
        }

        String pipelineName = request.getParameter("pipelineName");
        if (pipelineName != null) {
            Username username = user.asUsernameObject();
            if (request.getMethod().equalsIgnoreCase("get")) {
                if (!securityService.hasViewPermissionForPipeline(username, pipelineName)) {
                    response.sendError(HTTP_FORBIDDEN);
                    return false;
                }
            } else if (request.getMethod().equalsIgnoreCase("post") || request.getMethod().equalsIgnoreCase("put")) {
                String stageName = request.getParameter("stageName");
                if (stageName != null) {
                    if (!securityService.hasOperatePermissionForStage(username, pipelineName, stageName)) {
                        response.sendError(HTTP_FORBIDDEN);
                        return false;
                    }
                } else {
                    if (!securityService.hasOperatePermissionForPipeline(username, pipelineName)) {
                        response.sendError(HTTP_FORBIDDEN);
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static String requestedJobLocator(HttpServletRequest request) {
        return Stream.of("pipelineName", "pipelineCounter", "stageName", "stageCounter", "buildName")
            .map(request::getParameter)
            .collect(Collectors.joining("/"));
    }

    @Override
    public void postHandle(HttpServletRequest request, HttpServletResponse response, Object handler,
                           ModelAndView modelAndView) {
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
    }
}
