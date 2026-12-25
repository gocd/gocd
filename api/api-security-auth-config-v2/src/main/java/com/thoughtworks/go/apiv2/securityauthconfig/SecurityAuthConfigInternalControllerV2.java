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
package com.thoughtworks.go.apiv2.securityauthconfig;

import com.thoughtworks.go.api.ApiController;
import com.thoughtworks.go.api.ApiVersion;
import com.thoughtworks.go.api.CrudController;
import com.thoughtworks.go.api.base.EncryptedValues;
import com.thoughtworks.go.api.base.OutputWriter;
import com.thoughtworks.go.api.representers.JsonReader;
import com.thoughtworks.go.api.spring.ApiAuthorizationHelper;
import com.thoughtworks.go.api.util.GsonTransformer;
import com.thoughtworks.go.apiv2.securityauthconfig.representers.SecurityAuthConfigRepresenter;
import com.thoughtworks.go.apiv2.securityauthconfig.representers.VerifyConnectionResponseRepresenter;
import com.thoughtworks.go.config.SecurityAuthConfig;
import com.thoughtworks.go.config.exceptions.EntityType;
import com.thoughtworks.go.plugin.domain.common.VerifyConnectionResponse;
import com.thoughtworks.go.server.service.EntityHashingService;
import com.thoughtworks.go.server.service.SecurityAuthConfigService;
import com.thoughtworks.go.spark.GlobalExceptionMapper;
import com.thoughtworks.go.spark.Routes;
import com.thoughtworks.go.spark.spring.SparkSpringController;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import spark.Request;
import spark.Response;

import java.io.IOException;
import java.util.function.Consumer;

import static spark.Spark.*;

@Component
public class SecurityAuthConfigInternalControllerV2 extends ApiController implements SparkSpringController, CrudController<SecurityAuthConfig> {

    private final SecurityAuthConfigService securityAuthConfigService;
    private final ApiAuthorizationHelper apiAuthorizationHelper;
    private final EntityHashingService entityHashingService;

    @Autowired
    public SecurityAuthConfigInternalControllerV2(SecurityAuthConfigService securityAuthConfigService, ApiAuthorizationHelper apiAuthorizationHelper, EntityHashingService entityHashingService) {
        super(ApiVersion.v2);
        this.securityAuthConfigService = securityAuthConfigService;
        this.apiAuthorizationHelper = apiAuthorizationHelper;
        this.entityHashingService = entityHashingService;
    }

    @Override
    public String controllerBasePath() {
        return Routes.SecurityAuthConfigAPI.INTERNAL_BASE;
    }

    @Override
    public EncryptedValues encryptedValuesHandling() {
        // Verifying a connection only returns encrypted values which were submitted in the request
        return EncryptedValues.INCLUDED;
    }

    @Override
    public void setupRoutes(GlobalExceptionMapper exceptionMapper) {
        path(controllerBasePath(), () -> {
            before(Routes.SecurityAuthConfigAPI.VERIFY_CONNECTION, mimeType, this.apiAuthorizationHelper::checkAdminUserAnd403);

            post(Routes.SecurityAuthConfigAPI.VERIFY_CONNECTION, mimeType, this::verifyConnection);
        });
    }

    public String verifyConnection(Request request, Response response) throws IOException {
        SecurityAuthConfig securityAuthConfig = buildEntityFromRequestBody(request);
        VerifyConnectionResponse verifyConnectionResponse = securityAuthConfigService.verifyConnection(securityAuthConfig);

        if (!verifyConnectionResponse.isSuccessful()) {
            response.status(422);
        }

        return writerForTopLevelObject(request, response, writer -> VerifyConnectionResponseRepresenter.toJSON(writer, verifyConnectionResponse, securityAuthConfig));
    }

    @Override
    public String etagFor(SecurityAuthConfig entityFromServer) {
        return entityHashingService.hashForEntity(entityFromServer);
    }

    @Override
    public EntityType getEntityType() {
        return EntityType.SecurityAuthConfig;
    }

    @Override
    public SecurityAuthConfig doFetchEntityFromConfig(String id) {
        return securityAuthConfigService.findProfile(id);
    }

    @Override
    public SecurityAuthConfig buildEntityFromRequestBody(Request request) {
        JsonReader jsonReader = GsonTransformer.getInstance().jsonReaderFrom(request.body());
        return SecurityAuthConfigRepresenter.fromJSON(jsonReader);
    }

    @Override
    public Consumer<OutputWriter> jsonWriter(SecurityAuthConfig securityAuthConfig) {
        return outputWriter -> SecurityAuthConfigRepresenter.toJSON(outputWriter, securityAuthConfig);
    }
}
