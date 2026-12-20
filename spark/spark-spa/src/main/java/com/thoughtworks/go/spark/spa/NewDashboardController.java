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
package com.thoughtworks.go.spark.spa;

import com.thoughtworks.go.server.domain.Username;
import com.thoughtworks.go.server.service.PipelineConfigService;
import com.thoughtworks.go.server.service.SecurityService;
import com.thoughtworks.go.server.service.support.toggle.Toggles;
import com.thoughtworks.go.spark.GlobalExceptionMapper;
import com.thoughtworks.go.spark.Routes;
import com.thoughtworks.go.spark.SparkController;
import com.thoughtworks.go.spark.spring.SpaAuthorizationHelper;
import com.thoughtworks.go.util.SystemEnvironment;
import spark.ModelAndView;
import spark.Request;
import spark.Response;
import spark.TemplateEngine;

import java.util.Map;

import static spark.Spark.*;

public class NewDashboardController implements SparkController {
    private final SpaAuthorizationHelper authorizationHelper;
    private final TemplateEngine engine;
    private final SecurityService securityService;
    private final SystemEnvironment systemEnvironment;
    private final PipelineConfigService pipelineConfigService;

    public NewDashboardController(SpaAuthorizationHelper authorizationHelper, TemplateEngine engine, SecurityService securityService,
                                  SystemEnvironment systemEnvironment, PipelineConfigService pipelineConfigService) {
        this.authorizationHelper = authorizationHelper;
        this.engine = engine;
        this.securityService = securityService;
        this.systemEnvironment = systemEnvironment;
        this.pipelineConfigService = pipelineConfigService;
    }


    @Override
    public String controllerBasePath() {
        return Routes.NewDashboardSPA.BASE;
    }

    @Override
    public void setupRoutes(GlobalExceptionMapper exceptionMapper) {
        path(controllerBasePath(), () -> {
            before("", authorizationHelper::checkUserAnd403);
            get("", this::index, engine);
        });
    }

    public ModelAndView index(Request request, Response response) {
        Username username = currentUsername();
        if (pipelineConfigService.viewableGroupsFor(username).isEmpty() && securityService.canCreatePipelines(username)) {
            response.redirect("/go/admin/pipelines/create?group=defaultGroup");
            return null;
        }
        Map<String, Object> object = Map.of(
            "viewTitle", "Dashboard",
            "showEmptyPipelineGroups", Toggles.isToggleOn(Toggles.ALLOW_EMPTY_PIPELINE_GROUPS_DASHBOARD),
            "shouldShowAnalyticsIcon", showAnalyticsIcon(),
            "testDrive", Toggles.isToggleOn(Toggles.TEST_DRIVE)
        );
        return new ModelAndView(object, "new_dashboard/index.ftlh");
    }

    private boolean showAnalyticsIcon() {
        return !systemEnvironment.enableAnalyticsOnlyForAdmins() || securityService.hasAdminPermission(currentUsername());
    }
}

