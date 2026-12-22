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
package com.thoughtworks.go.config.update;

import com.thoughtworks.go.config.*;
import com.thoughtworks.go.config.commands.EntityConfigUpdateCommand;
import com.thoughtworks.go.config.exceptions.EntityType;
import com.thoughtworks.go.server.domain.Username;
import com.thoughtworks.go.server.service.ExternalArtifactsService;
import com.thoughtworks.go.server.service.GoConfigService;
import com.thoughtworks.go.server.service.SecurityService;
import com.thoughtworks.go.server.service.result.LocalizedOperationResult;

import java.util.Optional;
import java.util.function.Supplier;

import static com.thoughtworks.go.serverhealth.HealthStateType.forbidden;
import static com.thoughtworks.go.serverhealth.HealthStateType.notFound;

public abstract class PipelineConfigCommand implements EntityConfigUpdateCommand<PipelineConfig> {
    final PipelineConfig pipelineConfig;
    final GoConfigService goConfigService;
    private final ExternalArtifactsService externalArtifactsService;

    PipelineConfig preprocessedPipelineConfig;

    PipelineConfigCommand(PipelineConfig pipelineConfig, GoConfigService goConfigService, ExternalArtifactsService externalArtifactsService) {
        this.pipelineConfig = pipelineConfig;
        this.goConfigService = goConfigService;
        this.externalArtifactsService = externalArtifactsService;
    }

    @Override
    public void clearErrors() {
        Validatable.clearErrors(pipelineConfig);
    }

    @Override
    public PipelineConfig getPreprocessedEntityConfig() {
        return preprocessedPipelineConfig;
    }

    @Override
    public void encrypt(CruiseConfig preprocessedConfig) {
        preprocessedPipelineConfig = preprocessedConfig.getPipelineConfigByName(pipelineConfig.name());
        pipelineConfig.encryptSecureProperties(preprocessedConfig, preprocessedPipelineConfig);
    }

    void validatePublishAndFetchExternalConfigs(PipelineConfig pipelineConfig, CruiseConfig preprocessedConfig) {
        for (PluggableArtifactConfig pluggableArtifactConfig : pipelineConfig.getExternalArtifactConfigs()) {
            externalArtifactsService.validateExternalArtifactConfig(pluggableArtifactConfig, goConfigService.artifactStores().find(pluggableArtifactConfig.getStoreId()), true);
        }

        for (FetchPluggableArtifactTask fetchPluggableArtifactTask : pipelineConfig.getFetchExternalArtifactTasks()) {
            externalArtifactsService.validateFetchExternalArtifactTask(fetchPluggableArtifactTask, pipelineConfig, preprocessedConfig);
        }
    }


    /**
     * @return {@code true} if allowed (no denial); otherwise records the denial on {@code result} (FORBIDDEN → 403,
     * NOT_FOUND → 404) and returns {@code false}.
     */
    @SuppressWarnings("OptionalUsedAsFieldOrParameterType")
    static boolean authorize(Optional<SecurityService.Denial> denial, LocalizedOperationResult result, Supplier<String> forbiddenMessage, Supplier<String> notFoundMessage) {
        denial.ifPresent(d -> {
            switch (d) {
                case FORBIDDEN -> result.forbidden(forbiddenMessage.get(), forbidden());
                case NOT_FOUND -> result.notFound(notFoundMessage.get(), notFound());
            }
        });
        return denial.isEmpty();
    }

    /**
     * Group-admin authorization, shared by the pipeline-group commands and the pipeline commands (creating in /
     * moving to a group). {@code false} + a 403/404 on {@code result} when the user may not administer the group.
     */
    static boolean authorizeGroupAdmin(SecurityService securityService, Username currentUser, LocalizedOperationResult result, String groupName) {
        return authorize(securityService.deniedAdminForGroup(currentUser, groupName), result,
            () -> EntityType.PipelineGroup.forbiddenToEdit(groupName, currentUser.getUsername()),
            () -> EntityType.PipelineGroup.notFoundMessage(groupName));
    }

}
