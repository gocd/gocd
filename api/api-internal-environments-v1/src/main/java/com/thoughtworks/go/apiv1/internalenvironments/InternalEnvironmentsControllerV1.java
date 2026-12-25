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
package com.thoughtworks.go.apiv1.internalenvironments;

import com.thoughtworks.go.api.ApiController;
import com.thoughtworks.go.api.ApiVersion;
import com.thoughtworks.go.api.base.EncryptedValues;
import com.thoughtworks.go.api.base.JsonOutputWriter;
import com.thoughtworks.go.api.representers.JsonReader;
import com.thoughtworks.go.api.spring.ApiAuthorizationHelper;
import com.thoughtworks.go.api.util.GsonTransformer;
import com.thoughtworks.go.apiv1.internalenvironments.representers.MergedEnvironmentsRepresenter;
import com.thoughtworks.go.config.EnvironmentConfig;
import com.thoughtworks.go.config.exceptions.EntityType;
import com.thoughtworks.go.config.policy.SupportedAction;
import com.thoughtworks.go.config.policy.SupportedEntity;
import com.thoughtworks.go.server.service.AgentService;
import com.thoughtworks.go.server.service.EnvironmentConfigService;
import com.thoughtworks.go.spark.GlobalExceptionMapper;
import com.thoughtworks.go.spark.Routes;
import com.thoughtworks.go.spark.spring.SparkSpringController;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import spark.Request;
import spark.Response;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static spark.Spark.*;

@Component
public class InternalEnvironmentsControllerV1 extends ApiController implements SparkSpringController {
    private final ApiAuthorizationHelper apiAuthorizationHelper;
    private final EnvironmentConfigService environmentConfigService;
    private final AgentService agentService;

    @Autowired
    public InternalEnvironmentsControllerV1(ApiAuthorizationHelper apiAuthorizationHelper, EnvironmentConfigService environmentConfigService, AgentService agentService) {
        super(ApiVersion.v1);
        this.apiAuthorizationHelper = apiAuthorizationHelper;
        this.environmentConfigService = environmentConfigService;
        this.agentService = agentService;
    }

    @Override
    public String controllerBasePath() {
        return Routes.InternalEnvironments.BASE;
    }

    @Override
    public void setupRoutes(GlobalExceptionMapper exceptionMapper) {
        path(controllerBasePath(), () -> {

            before("", mimeType, this.apiAuthorizationHelper::checkAdminUserAnd403);

            before(Routes.InternalEnvironments.ENV_NAME, mimeType, (request, response) -> {
                if (request.requestMethod().equalsIgnoreCase("GET")) {
                    apiAuthorizationHelper.checkUserAnd403(request, response);
                } else {    // this is a PATCH request to update agent association
                    apiAuthorizationHelper.checkUserHasPermissions(currentUsername(), SupportedAction.ADMINISTER, SupportedEntity.ENVIRONMENT, request.params("env_name"));
                }
            });

            get("", mimeType, this::index);
            get("/merged", mimeType, this::indexMergedEnvironments);
            patch(Routes.InternalEnvironments.ENV_NAME, mimeType, this::updateAgentAssociation);
        });
    }

    public String index(Request request, Response response) throws IOException {
        return JsonOutputWriter.OBJECT_MAPPER.writeValueAsString(environmentConfigService.getEnvironmentNames());
    }

    public String indexMergedEnvironments(Request request, Response response) throws IOException {
        List<EnvironmentConfig> userSpecificEnvironments = new ArrayList<>();
        for (EnvironmentConfig env : environmentConfigService.getAllMergedEnvironments()) {
            if (apiAuthorizationHelper.hasPolicyPermission(currentUsername(), getAction(request), SupportedEntity.ENVIRONMENT, env.name().toString())) {
                userSpecificEnvironments.add(env);
            }
        }

        return writerForTopLevelObject(request, response, EncryptedValues.includedIf(this::canAdminister, userSpecificEnvironments), outputWriter -> MergedEnvironmentsRepresenter.toJSON(outputWriter, userSpecificEnvironments));
    }

    private boolean canAdminister(EnvironmentConfig environmentConfig) {
        return apiAuthorizationHelper.hasPolicyPermission(currentUsername(), SupportedAction.ADMINISTER, SupportedEntity.ENVIRONMENT, environmentConfig.name().toString());
    }

    String updateAgentAssociation(Request request, Response response) {
        String envName = request.params("env_name");
        EnvironmentConfig envConfig = environmentConfigService.getEnvironmentConfig(envName);
        JsonReader jsonReader = GsonTransformer.getInstance().jsonReaderFrom(request.body());
        JsonReader agents = jsonReader.readJsonObject("agents");

        List<String> uuidsToAssociate = agents.readStringArrayIfPresent("add").orElse(Collections.emptyList());
        List<String> uuidsToRemove = agents.readStringArrayIfPresent("remove").orElse(Collections.emptyList());

        if (!uuidsToAssociate.isEmpty() || !uuidsToRemove.isEmpty()) {
            agentService.updateAgentsAssociationOfEnvironment(envConfig, uuidsToAssociate, uuidsToRemove);
        }
        return renderMessage(response, 200, EntityType.Environment.updateSuccessful(envName));
    }
}
