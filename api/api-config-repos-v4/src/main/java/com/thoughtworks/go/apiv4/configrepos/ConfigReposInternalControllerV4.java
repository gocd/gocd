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
package com.thoughtworks.go.apiv4.configrepos;

import com.thoughtworks.go.api.ApiVersion;
import com.thoughtworks.go.api.abstractmaterialtest.AbstractMaterialTestController;
import com.thoughtworks.go.api.base.EncryptedValues;
import com.thoughtworks.go.api.spring.ApiAuthorizationHelper;
import com.thoughtworks.go.apiv4.configrepos.representers.ConfigRepoWithResultListRepresenter;
import com.thoughtworks.go.config.GoConfigRepoConfigDataSource;
import com.thoughtworks.go.config.PartialConfigParseResult;
import com.thoughtworks.go.config.PipelineConfigs;
import com.thoughtworks.go.config.materials.PasswordDeserializer;
import com.thoughtworks.go.config.materials.ScmMaterialConfig;
import com.thoughtworks.go.config.policy.SupportedAction;
import com.thoughtworks.go.config.remote.ConfigRepoConfig;
import com.thoughtworks.go.domain.materials.Material;
import com.thoughtworks.go.server.materials.MaterialUpdateService;
import com.thoughtworks.go.server.service.*;
import com.thoughtworks.go.spark.GlobalExceptionMapper;
import com.thoughtworks.go.spark.Routes;
import com.thoughtworks.go.spark.Routes.ConfigRepos;
import com.thoughtworks.go.spark.spring.SparkSpringController;
import com.thoughtworks.go.util.SystemEnvironment;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import spark.Request;
import spark.Response;

import java.io.IOException;
import java.util.*;

import static com.thoughtworks.go.config.policy.SupportedEntity.CONFIG_REPO;
import static com.thoughtworks.go.server.util.DigestMixin.digestMany;
import static java.util.function.Predicate.not;
import static java.util.stream.Collectors.toList;
import static spark.Spark.*;

@Component
public class ConfigReposInternalControllerV4 extends AbstractMaterialTestController implements SparkSpringController {

    private final ConfigRepoService service;
    private final GoConfigRepoConfigDataSource dataSource;
    private final ApiAuthorizationHelper authHelper;
    private final MaterialUpdateService mus;
    private final MaterialConfigConverter converter;
    private final EnvironmentConfigService environmentConfigService;
    private final PipelineConfigsService pipelineConfigsService;
    private final EntityHashingService entityHashingService;

    @Autowired
    public ConfigReposInternalControllerV4(ApiAuthorizationHelper authHelper, ConfigRepoService service, GoConfigRepoConfigDataSource dataSource, MaterialUpdateService mus, MaterialConfigConverter converter, EnvironmentConfigService environmentConfigService, PipelineConfigsService pipelineConfigsService,
                                           GoConfigService goConfigService, PasswordDeserializer passwordDeserializer, MaterialConfigConverter materialConfigConverter, SystemEnvironment systemEnvironment, SecretParamResolver secretParamResolver, EntityHashingService entityHashingService) {
        super(ApiVersion.v4, goConfigService, passwordDeserializer, materialConfigConverter, systemEnvironment, secretParamResolver);
        this.service = service;
        this.dataSource = dataSource;
        this.authHelper = authHelper;
        this.mus = mus;
        this.converter = converter;
        this.environmentConfigService = environmentConfigService;
        this.pipelineConfigsService = pipelineConfigsService;
        this.entityHashingService = entityHashingService;
    }

    @Override
    public String controllerBasePath() {
        return ConfigRepos.INTERNAL_BASE;
    }

    @Override
    public void setupRoutes(GlobalExceptionMapper exceptionMapper) {
        path(controllerBasePath(), () -> {
            before("", mimeType, authHelper::checkUserAnd403);

            before(Routes.ConfigRepos.CHECK_CONNECTION_PATH, mimeType, this::authorize);

            get(ConfigRepos.INDEX_PATH, mimeType, this::listRepos);
            post(Routes.ConfigRepos.CHECK_CONNECTION_PATH, mimeType, this::testConnection);
        });
    }

    String listRepos(Request req, Response res) throws IOException {
        List<ConfigRepoWithResult> userSpecificRepos = allRepos().stream()
                .filter(repo -> authHelper.hasPolicyPermission(currentUsername(), getAction(req), CONFIG_REPO, repo.repo().getId()))
                .collect(toList());

        final EncryptedValues encryptedValues = EncryptedValues.includedIf(repo -> canAdminister(repo.repo()), userSpecificRepos);
        final String etag = etagFor(userSpecificRepos, encryptedValues);

        setEtagHeader(res, etag);

        if (fresh(req, etag)) {
            return notModified(res);
        }
        Map<String, List<String>> autoSuggestions = new HashMap<>();
        List<String> pipelineNames = new ArrayList<>();
        List<String> pipelineGroupNames = new ArrayList<>();

        List<String> envNames = environmentConfigService.getEnvironmentNames();
        List<PipelineConfigs> groupsForUser = pipelineConfigsService.getGroupsForUser(currentUsernameCis().toString());
        groupsForUser.forEach(grp -> {
            pipelineGroupNames.add(grp.getGroup());
            pipelineNames.addAll(grp.getPipelines().stream().map(pipelineConfig -> pipelineConfig.name().toString()).toList());
        });

        autoSuggestions.put("environment", envNames);
        autoSuggestions.put("pipeline_group", pipelineGroupNames);
        autoSuggestions.put("pipeline", pipelineNames);

        return writerForTopLevelObject(req, res, encryptedValues, w -> ConfigRepoWithResultListRepresenter.toJSON(w, userSpecificRepos, autoSuggestions));
    }

    private String etagFor(List<ConfigRepoWithResult> repos, EncryptedValues encryptedValues) {
        return varyEtag(
                digestMany(repos.stream().map(this::etagFor)),
                repos.stream().filter(not(encryptedValues::includedFor)).map(repo -> repo.repo().getId()).toList());
    }

    private String etagFor(ConfigRepoWithResult entity) {
        return digestMany(
                entityHashingService.hashForEntity(entity.repo()),
                entityHashingService.hashForEntity(entity.result()),
                String.valueOf(entity.isMaterialUpdateInProgress())
        );
    }

    private List<ConfigRepoWithResult> allRepos() {
        return service.getConfigRepos().stream().map(r -> {
            PartialConfigParseResult result = dataSource.getLastParseResult(r.getRepo());
            return new ConfigRepoWithResult(r, result, isMaterialUpdateInProgress(r));
        }).collect(toList());
    }

    private boolean isMaterialUpdateInProgress(ConfigRepoConfig configRepoConfig) {
        return mus.isInProgress(converter.toMaterial(configRepoConfig.getRepo()));
    }

    private boolean canAdminister(ConfigRepoConfig repo) {
        return authHelper.hasPolicyPermission(currentUsername(), SupportedAction.ADMINISTER, CONFIG_REPO, repo.getId());
    }

    private void authorize(Request request, Response response) {
        authHelper.checkUserHasPermissions(currentUsername(), getAction(request), CONFIG_REPO, request.params(":id"));
    }

    @Override
    protected Material resolveTestMaterial(Request request, ScmMaterialConfig materialConfig) {
        // Config repo id has been authorized for the user (even if repo not yet created) so is safe to use for secret rules.
        return resolveMaterialSecretsFor(materialConfig, (resolver, material) -> resolver.resolveForConfigRepo(material, request.params(":id")));
    }
}
