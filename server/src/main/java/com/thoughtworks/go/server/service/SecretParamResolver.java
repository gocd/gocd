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
package com.thoughtworks.go.server.service;

import com.thoughtworks.go.config.*;
import com.thoughtworks.go.config.elastic.ClusterProfile;
import com.thoughtworks.go.config.elastic.ElasticProfile;
import com.thoughtworks.go.config.materials.PackageMaterial;
import com.thoughtworks.go.config.materials.PluggableSCMMaterial;
import com.thoughtworks.go.config.materials.ScmMaterial;
import com.thoughtworks.go.config.remote.ConfigRepoConfig;
import com.thoughtworks.go.domain.materials.Material;
import com.thoughtworks.go.domain.packagerepository.PackageDefinition;
import com.thoughtworks.go.domain.packagerepository.PackageRepository;
import com.thoughtworks.go.domain.scm.SCM;
import com.thoughtworks.go.plugin.access.secrets.SecretsExtension;
import com.thoughtworks.go.plugin.domain.secrets.Secret;
import com.thoughtworks.go.remote.work.BuildAssignment;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static java.lang.String.format;
import static java.util.stream.Collectors.groupingBy;

@Component
public class SecretParamResolver {
    private static final Logger LOGGER = LoggerFactory.getLogger(SecretParamResolver.class);
    private final SecretsExtension secretsExtension;
    private final GoConfigService goConfigService;
    private final RulesService rulesService;

    @Autowired
    public SecretParamResolver(SecretsExtension secretsExtension, GoConfigService goConfigService, RulesService rulesService) {
        this.secretsExtension = secretsExtension;
        this.goConfigService = goConfigService;
        this.rulesService = rulesService;
    }

    public void resolve(List<Material> materials) {
        materials.stream()
                .filter(material -> material instanceof SecretParamAware)
                .forEach(this::resolve);
    }

    public void resolve(Material material) {
        if (material instanceof ScmMaterial scmMaterial) {
            this.resolve(scmMaterial);
        } else if (material instanceof PluggableSCMMaterial pluggableSCMMaterial) {
            this.resolve(pluggableSCMMaterial);
        } else if (material instanceof PackageMaterial packageMaterial) {
            this.resolve(packageMaterial);
        }
    }

    private void resolve(ScmMaterial scmMaterial) {
        if (scmMaterial.hasSecretParams()) {
            rulesService.validateSecretConfigReferences(scmMaterial);

            resolve(scmMaterial.getSecretParams());
        } else if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("No secret params to resolve in SCM material {}.", scmMaterial.getDisplayName());
        }
    }

    // Method used for check_connection in new/existing pipeline flow; caller must have authorized the group
    public void resolveForPipelineGroup(ScmMaterial scmMaterial, @NotNull String pipelineGroupName) {
        resolveFor(scmMaterial, PipelineConfigs.class, pipelineGroupName, "in Pipeline Group:");
    }

    // Method used for check_connection in new/existing config repository flow; caller must have authorized the config repo id
    public void resolveForConfigRepo(ScmMaterial scmMaterial, @NotNull String configRepoId) {
        resolveFor(scmMaterial, ConfigRepoConfig.class, configRepoId, "for Configuration Repository:");
    }

    private void resolveFor(ScmMaterial scmMaterial, Class<? extends Validatable> entityClass, String entityName, String entityDescription) {
        if (scmMaterial.hasSecretParams()) {
            rulesService.validateSecretConfigReferences(scmMaterial.getSecretParams(), entityClass, entityName, format("Material with url: '%s' %s", scmMaterial.getUriForDisplay(), entityDescription));
            resolve(scmMaterial.getSecretParams());
        } else if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("No secret params to resolve in SCM material {} {} {}.", scmMaterial.getDisplayName(), entityDescription, entityName);
        }
    }

    private void resolve(PluggableSCMMaterial material) {
        if (material.hasSecretParams()) {
            rulesService.validateSecretConfigReferences(material);

            resolve(material.getSecretParams());
        } else if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("No secret params to resolve in pluggable SCM material {}.", material.getDisplayName());
        }
    }

    public void resolve(PackageMaterial material) {
        if (material.hasSecretParams()) {
            rulesService.validateSecretConfigReferences(material);
            resolve(material.getSecretParams());
        } else if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("No secret params to resolve in package material {}.", material.getDisplayName());
        }
    }

    public void resolve(BuildAssignment buildAssignment) {
        if (buildAssignment.hasSecretParams()) {
            rulesService.validateSecretConfigReferences(buildAssignment);
            resolve(buildAssignment.getSecretParams());
        } else if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("No secret params available in build assignment {}.", buildAssignment.getJobIdentifier());
        }
    }

    public void resolve(EnvironmentConfig environmentConfig) {
        if (environmentConfig.hasSecretParams()) {
            rulesService.validateSecretConfigReferences(environmentConfig);
            resolve(environmentConfig.getSecretParams());
        } else if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("No secret params available in environment {}.", environmentConfig.name());
        }
    }

    public void resolve(SCM scmConfig) {
        if (scmConfig.hasSecretParams()) {
            rulesService.validateSecretConfigReferences(scmConfig);
            resolve(scmConfig.getSecretParams());
        } else if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("No secret params available in pluggable SCM {}.", scmConfig.getName());
        }
    }

    public void resolve(PackageRepository packageRepository) {
        if (packageRepository.hasSecretParams()) {
            rulesService.validateSecretConfigReferences(packageRepository);
            resolve(packageRepository.getSecretParams());
        } else if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("No secret params available in package repository {}.", packageRepository.getName());
        }
    }

    public void resolve(PackageDefinition packageDefinition) {
        if (packageDefinition.hasSecretParams()) {
            rulesService.validateSecretConfigReferences(packageDefinition);
            resolve(packageDefinition.getSecretParams());
        } else if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("No secret params available in package definition {}.", packageDefinition.getName());
        }
    }

    public void resolve(ClusterProfile clusterProfile) {
        if (clusterProfile.hasSecretParams()) {
            rulesService.validateSecretConfigReferences(clusterProfile);
            resolve(clusterProfile.getSecretParams());
        } else if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("No secret params available in cluster profile {}.", clusterProfile.getId());
        }
    }

    public void resolve(ElasticProfile elasticProfile) {
        if (elasticProfile.hasSecretParams()) {
            rulesService.validateSecretConfigReferences(elasticProfile);
            resolve(elasticProfile.getSecretParams());
        } else if (LOGGER.isDebugEnabled()) {
            LOGGER.debug("No secret params available in elastic profile {} in cluster profile {}.", elasticProfile.getId(), elasticProfile.getClusterProfileId());
        }
    }

    protected void resolve(SecretParams secretParams) {
        secretParams.groupBySecretConfigId().forEach(lookupAndUpdateSecretParamsValue());
    }

    private BiConsumer<String, SecretParams> lookupAndUpdateSecretParamsValue() {
        return (secretConfigId, secretParamsToResolve) -> {
            Map<String, List<SecretParam>> secretParamMap = secretParamsToResolve.stream().collect(groupingBy(SecretParam::getKey, Collectors.toList()));
            final SecretConfig secretConfig = goConfigService.cruiseConfig().getSecretConfigs().find(secretConfigId);

            if (LOGGER.isDebugEnabled()) {
                LOGGER.debug("Resolving secret params '{}' using secret config '{}'", secretParamMap.keySet(), secretConfig.getId());
            }
            List<Secret> resolvedSecrets = secretsExtension.lookupSecrets(secretConfig.getPluginId(), secretConfig, secretParamMap.keySet());
            if (LOGGER.isDebugEnabled()) {
                LOGGER.debug("Resolved secret size '{}'", resolvedSecrets.size());
                LOGGER.debug("Updating secret params '{}' with values.", secretParamMap.keySet());
            }

            resolvedSecrets.forEach(assignValue(secretParamMap));
            if (LOGGER.isDebugEnabled()) {
                LOGGER.debug("Secret params '{}' updated with values.", secretParamMap.keySet());
            }
        };
    }

    private Consumer<Secret> assignValue(Map<String, List<SecretParam>> secretParamMap) {
        return secret -> secretParamMap.get(secret.getKey()).forEach(secretParam -> secretParam.setValue(secret.getValue()));
    }
}
