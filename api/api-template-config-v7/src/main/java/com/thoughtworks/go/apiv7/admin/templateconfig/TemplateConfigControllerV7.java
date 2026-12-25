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
package com.thoughtworks.go.apiv7.admin.templateconfig;


import com.thoughtworks.go.api.ApiController;
import com.thoughtworks.go.api.ApiVersion;
import com.thoughtworks.go.api.CrudController;
import com.thoughtworks.go.api.base.EncryptedValues;
import com.thoughtworks.go.api.base.OutputWriter;
import com.thoughtworks.go.api.representers.JsonReader;
import com.thoughtworks.go.api.spring.ApiAuthorizationHelper;
import com.thoughtworks.go.api.util.GsonTransformer;
import com.thoughtworks.go.apiv7.admin.templateconfig.representers.ParametersRepresenter;
import com.thoughtworks.go.apiv7.admin.templateconfig.representers.TemplateConfigRepresenter;
import com.thoughtworks.go.apiv7.admin.templateconfig.representers.TemplatesConfigRepresenter;
import com.thoughtworks.go.config.CaseInsensitiveString;
import com.thoughtworks.go.config.ParamsConfig;
import com.thoughtworks.go.config.PipelineTemplateConfig;
import com.thoughtworks.go.config.TemplateToPipelines;
import com.thoughtworks.go.config.exceptions.EntityType;
import com.thoughtworks.go.server.domain.Username;
import com.thoughtworks.go.server.newsecurity.utils.SessionUtils;
import com.thoughtworks.go.server.service.EntityHashingService;
import com.thoughtworks.go.server.service.TemplateConfigService;
import com.thoughtworks.go.server.service.result.HttpLocalizedOperationResult;
import com.thoughtworks.go.spark.GlobalExceptionMapper;
import com.thoughtworks.go.spark.Routes;
import com.thoughtworks.go.spark.spring.SparkSpringController;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import spark.Request;
import spark.Response;
import spark.route.HttpMethod;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import static com.thoughtworks.go.api.util.HaltApiResponses.*;
import static spark.Spark.*;

@Component
public class TemplateConfigControllerV7 extends ApiController implements SparkSpringController, CrudController<PipelineTemplateConfig> {

    private final TemplateConfigService templateConfigService;
    private final ApiAuthorizationHelper apiAuthorizationHelper;
    private final EntityHashingService entityHashingService;

    @Autowired
    public TemplateConfigControllerV7(TemplateConfigService templateConfigService, ApiAuthorizationHelper apiAuthorizationHelper, EntityHashingService entityHashingService) {
        super(ApiVersion.v7);
        this.templateConfigService = templateConfigService;
        this.apiAuthorizationHelper = apiAuthorizationHelper;
        this.entityHashingService = entityHashingService;
    }

    @Override
    public String etagFor(PipelineTemplateConfig pipelineTemplateConfig) {
        return entityHashingService.hashForEntity(pipelineTemplateConfig);
    }

    @Override
    public EntityType getEntityType() {
        return EntityType.Template;
    }

    @Override
    public PipelineTemplateConfig doFetchEntityFromConfig(String name) {
        return templateConfigService.loadForView(name, new HttpLocalizedOperationResult());
    }

    @Override
    public PipelineTemplateConfig buildEntityFromRequestBody(Request req) {
        JsonReader jsonReader = GsonTransformer.getInstance().jsonReaderFrom(req.body());
        return TemplateConfigRepresenter.fromJSON(jsonReader);
    }

    @Override
    public Consumer<OutputWriter> jsonWriter(PipelineTemplateConfig templateConfig) {
        return writer -> TemplateConfigRepresenter.toJSON(writer, templateConfig);
    }

    @Override
    public String controllerBasePath() {
        return Routes.PipelineTemplateConfig.BASE;
    }

    @Override
    public void setupRoutes(GlobalExceptionMapper exceptionMapper) {
        path(controllerPath(), () -> {
            before("", mimeType, onlyOn(apiAuthorizationHelper::checkAnyPipelineGroupAdminUserAnd403, HttpMethod.post));
            before("", mimeType, onlyOn(apiAuthorizationHelper::checkAnyTemplateViewUserAnd403, HttpMethod.get, HttpMethod.head));
            before(Routes.PipelineTemplateConfig.NAME, mimeType, onlyOn(apiAuthorizationHelper::checkViewAccessToTemplateAnd403, HttpMethod.get, HttpMethod.head));
            before(Routes.PipelineTemplateConfig.NAME, mimeType, onlyOn(apiAuthorizationHelper::checkAdminOrTemplateAdminAnd403, HttpMethod.put, HttpMethod.patch, HttpMethod.delete));
            before(Routes.PipelineTemplateConfig.PARAMETERS, mimeType, apiAuthorizationHelper::checkViewAccessToTemplateAnd403);

            get("", mimeType, this::index);
            post("", mimeType, this::create);

            get(Routes.PipelineTemplateConfig.NAME, mimeType, this::show);
            get(Routes.PipelineTemplateConfig.PARAMETERS, mimeType, this::showParameters);
            put(Routes.PipelineTemplateConfig.NAME, mimeType, this::update);
            delete(Routes.PipelineTemplateConfig.NAME, mimeType, this::destroy);
        });
    }

    public String index(Request req, Response res) throws IOException {
        List<TemplateToPipelines> templatesList = templateConfigService.getTemplatesList(currentUsername());

        return writerForTopLevelObject(req, res, writer -> TemplatesConfigRepresenter.toJSON(writer, templatesList));
    }

    public String destroy(Request req, Response res) throws IOException {
        PipelineTemplateConfig existingTemplateConfig = fetchEntityFromConfig(req.params("template_name"));

        HttpLocalizedOperationResult result = new HttpLocalizedOperationResult();
        templateConfigService.deleteTemplateConfig(SessionUtils.currentUsername(), existingTemplateConfig, result);


        return renderHTTPOperationResult(result, req, res);
    }

    public String update(Request req, Response res) {
        PipelineTemplateConfig existingTemplateConfig = fetchEntityFromConfig(req.params("template_name"));
        PipelineTemplateConfig templateConfigFromRequest = buildEntityFromRequestBody(req);

        if (isRenameAttempt(existingTemplateConfig, templateConfigFromRequest)) {
            throw haltBecauseRenameOfEntityIsNotSupported("templates");
        }

        if (isPutRequestStale(req, existingTemplateConfig)) {
            throw haltBecauseEtagDoesNotMatch("template", existingTemplateConfig.name());
        }

        HttpLocalizedOperationResult result = new HttpLocalizedOperationResult();
        templateConfigService.updateTemplateConfig(SessionUtils.currentUsername(), templateConfigFromRequest, result, etagFor(existingTemplateConfig));
        return handleCreateOrUpdateResponse(req, res, templateConfigFromRequest, result);
    }

    public String create(Request req, Response res) {
        PipelineTemplateConfig templateConfigFromRequest = buildEntityFromRequestBody(req);

        haltIfEntityBySameNameInRequestExists(templateConfigFromRequest, new HttpLocalizedOperationResult());

        HttpLocalizedOperationResult result = new HttpLocalizedOperationResult();

        Username userName = SessionUtils.currentUsername();
        templateConfigService.createTemplateConfig(userName, templateConfigFromRequest, result);

        return handleCreateOrUpdateResponse(req, res, templateConfigFromRequest, result);
    }

    public String show(Request req, Response res) throws IOException {
        PipelineTemplateConfig templateConfig = fetchEntityFromConfig(req.params("template_name"));
        EncryptedValues encryptedValues = encryptedValuesHandling(templateConfig);
        String etag = etagFor(templateConfig, encryptedValues);
        if (fresh(req, etag)) {
            return notModified(res);
        } else {
            setEtagHeader(res, etag);
            return writerForTopLevelObject(req, res, encryptedValues, writer -> TemplateConfigRepresenter.toJSON(writer, templateConfig));
        }
    }

    public String showParameters(Request req, Response res) throws IOException {
        PipelineTemplateConfig templateConfig = fetchEntityFromConfig(req.params("template_name"));
        ParamsConfig paramConfigs = templateConfig.referredParams();
        String etagFromServer = entityHashingService.hashForEntity(paramConfigs);
        if (fresh(req, etagFromServer)) {
            return notModified(res);
        } else {
            setEtagHeader(res, etagFromServer);
            return writerForTopLevelObject(req, res, writer -> ParametersRepresenter.toJSON(writer, templateConfig.name().toString(), paramConfigs));
        }
    }

    @Override
    public EncryptedValues encryptedValuesHandling(PipelineTemplateConfig templateConfig) {
        return EncryptedValues.includedIf(apiAuthorizationHelper.hasAdminPermissionForTemplate(templateConfig.name()));
    }

    private boolean isRenameAttempt(PipelineTemplateConfig existingTemplateConfig, PipelineTemplateConfig templateConfigFromRequest) {
        return !existingTemplateConfig.name().equals(templateConfigFromRequest.name());
    }


    private void haltIfEntityBySameNameInRequestExists(PipelineTemplateConfig templateConfig, HttpLocalizedOperationResult result) {
        CaseInsensitiveString name = Optional.ofNullable(templateConfig.name())
            .orElseThrow(() -> haltBecauseOfReason("Template name must be specified for creating a template."));

        if (templateConfigService.loadForView(name.toString(), result) == null) {
            return;
        }
        templateConfig.addError("name", EntityType.Template.alreadyExists(name));
        throw haltBecauseEntityAlreadyExists(jsonWriter(templateConfig), "template", name);
    }
}
