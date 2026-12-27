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
import com.thoughtworks.go.domain.JobIdentifier;
import com.thoughtworks.go.domain.packagerepository.PackageDefinition;
import com.thoughtworks.go.domain.packagerepository.PackageRepository;
import com.thoughtworks.go.domain.scm.SCM;
import com.thoughtworks.go.remote.work.BuildAssignment;
import com.thoughtworks.go.server.exceptions.RulesViolationException;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static com.thoughtworks.go.config.CaseInsensitiveString.cis;
import static com.thoughtworks.go.server.exceptions.RulesViolationException.throwCannotRefer;
import static com.thoughtworks.go.server.exceptions.RulesViolationException.throwSecretConfigNotFound;
import static java.lang.String.format;
import static java.util.function.Predicate.not;
import static java.util.stream.Collectors.joining;

@Service
public class RulesService {
    private static final Logger LOGGER = LoggerFactory.getLogger(RulesService.class);
    private final GoConfigService goConfigService;

    @Autowired
    public RulesService(GoConfigService goConfigService) {
        this.goConfigService = goConfigService;
    }

    public boolean validateSecretConfigReferences(ScmMaterial scmMaterial) {
        SecretParams secretParams = scmMaterial.getSecretParams();
        List<CaseInsensitiveString> pipelinesUsingSameSecret = goConfigService.pipelinesWithMaterialAndSecrets(scmMaterial.getFingerprint(), secretParams);
        List<ConfigRepoConfig> configReposUsingSameSecret = goConfigService.configReposWithMaterialAndSecrets(scmMaterial.getFingerprint(), secretParams);

        List<String> errors = Stream.concat(
            pipelinesUsingSameSecret.stream()
                .map(name -> errorsFor("Pipeline", name.toString(), secretParams, secretConfig -> canRefer(secretConfig, name))),
            configReposUsingSameSecret.stream()
                .map(repo -> errorsFor("Configuration Repository", repo.getId(), secretParams, secretConfig -> secretConfig.canRefer(ConfigRepoConfig.class, repo.getId())))
        ).filter(not(String::isEmpty)).toList();

        if (!errors.isEmpty()) {
            boolean noneHavePermission = errors.size() == pipelinesUsingSameSecret.size() + configReposUsingSameSecret.size();

            // Materials are shared, so only one of those using the secret needs permission
            if (noneHavePermission) {
                throw new RulesViolationException(String.join("\n", errors));
            }
            if (LOGGER.isDebugEnabled()) {
                LOGGER.debug("[Material Update] Allowed, although some using the same secret do not have permission: {}", String.join("\n", errors));
            }
        }
        return true;
    }

    private boolean canRefer(SecretConfig secretConfig, CaseInsensitiveString pipelineName) {
        PipelineConfigs group = goConfigService.findGroupByPipeline(pipelineName);
        return secretConfig.canRefer(group.getClass(), group.getGroup());
    }

    private String errorsFor(String entityType, String entityName, SecretParams secretParams, Predicate<SecretConfig> canRefer) {
        return secretParams.stream().map(SecretParam::getSecretConfigId).distinct().flatMap(secretConfigId -> {
            SecretConfig secretConfig = goConfigService.getSecretConfigById(secretConfigId);
            if (secretConfig == null) {
                return Stream.of(format("%s '%s' is referring to non-existent secret config '%s'.", entityType, entityName, secretConfigId));
            } else if (!canRefer.test(secretConfig)) {
                return Stream.of(format("%s '%s' does not have permission to refer to secrets using secret config '%s'", entityType, entityName, secretConfigId));
            }
            return Stream.empty();
        }).collect(joining("\n"));
    }

    public void validateSecretConfigReferences(PluggableSCMMaterial pluggableSCMMaterial) {
        SCM scmConfig = pluggableSCMMaterial.getScmConfig();
        validateSecretConfigReferences(scmConfig);
    }

    public void validateSecretConfigReferences(PackageMaterial packageMaterial) {
        PackageRepository pkgRepository = packageMaterial.getPackageDefinition().getRepository();
        Map<CaseInsensitiveString, StringBuilder> errors = validate(packageMaterial.getSecretParams(), pkgRepository.getClass(), pkgRepository.getName(), "Package Material");

        if (!errors.isEmpty()) {
            throw new RulesViolationException(errorString(errors));
        }
    }

    public boolean validateSecretConfigReferences(EnvironmentConfig environmentConfig) {
        SecretParams secretParams = environmentConfig.getSecretParams();
        validateSecretConfigReferences(secretParams, environmentConfig.getClass(), environmentConfig.name().toString(), "Environment");
        return true;
    }

    public void validateSecretConfigReferences(BuildAssignment buildAssignment) {
        SecretParams secretParams = buildAssignment.getSecretParams();
        JobIdentifier jobIdentifier = buildAssignment.getJobIdentifier();
        PipelineConfigs group = goConfigService.findGroupByPipeline(cis(jobIdentifier.getPipelineName()));
        String errorMessagePrefix = format("Job: '%s' in Pipeline: '%s' and Pipeline Group:", jobIdentifier.getBuildName(), jobIdentifier.getPipelineName());
        validateSecretConfigReferences(secretParams, group.getClass(), group.getGroup(), errorMessagePrefix);
    }

    public void validateSecretConfigReferences(SCM scmConfig) {
        Map<CaseInsensitiveString, StringBuilder> ruleViolationErrors = validate(scmConfig.getSecretParams(), scmConfig.getClass(), scmConfig.getName(), "Pluggable SCM");

        if (!ruleViolationErrors.isEmpty()) {
            throw new RulesViolationException(errorString(ruleViolationErrors));
        }
    }

    public void validateSecretConfigReferences(PackageRepository packageRepository) {
        Map<CaseInsensitiveString, StringBuilder> errors = validate(packageRepository.getSecretParams(), packageRepository.getClass(), packageRepository.getName(), "Package Repository");

        if (!errors.isEmpty()) {
            throw new RulesViolationException(errorString(errors));
        }
    }

    public void validateSecretConfigReferences(PackageDefinition packageDefinition) {
        Map<CaseInsensitiveString, StringBuilder> errors = validate(packageDefinition.getSecretParams(), packageDefinition.getRepository().getClass(), packageDefinition.getRepository().getName(), "Package Repository");

        if (!errors.isEmpty()) {
            throw new RulesViolationException(errorString(errors));
        }
    }

    public void validateSecretConfigReferences(ClusterProfile clusterProfile) {
        Map<CaseInsensitiveString, StringBuilder> errors = validate(clusterProfile.getSecretParams(), clusterProfile.getClass(), clusterProfile.getId(), "Cluster Profile");

        if (!errors.isEmpty()) {
            throw new RulesViolationException(errorString(errors));
        }
    }

    public void validateSecretConfigReferences(ElasticProfile elasticProfile) {
        Map<CaseInsensitiveString, StringBuilder> errors = validate(elasticProfile.getSecretParams(), ClusterProfile.class, elasticProfile.getClusterProfileId(), "Cluster Profile");

        if (!errors.isEmpty()) {
            throw new RulesViolationException(errorString(errors));
        }
    }

    void validateSecretConfigReferences(SecretParams secretParams, Class<? extends Validatable> entityClass, String entityName, String entityNameOrErrorMessagePrefix) {
        secretParams.forEach(secretParam -> {
            SecretConfig secretConfig = goConfigService.cruiseConfig().getSecretConfigs().find(secretParam.getSecretConfigId());

            if (secretConfig == null) {
                throwSecretConfigNotFound(entityNameOrErrorMessagePrefix, entityName, secretParam.getSecretConfigId());
            }

            if (!secretConfig.canRefer(entityClass, entityName)) {
                throwCannotRefer(entityNameOrErrorMessagePrefix, entityName, secretParam.getSecretConfigId());
            }
        });
    }

    private void addError(@NotNull Map<CaseInsensitiveString, StringBuilder> pipelinesWithErrors, CaseInsensitiveString pipelineName, String message) {
        pipelinesWithErrors.computeIfAbsent(pipelineName, k -> new StringBuilder())
            .append(message)
            .append('\n');
    }

    private String errorString(Map<CaseInsensitiveString, StringBuilder> errors) {
        return String.join("\n", errors.values()).trim();
    }

    private Map<CaseInsensitiveString, StringBuilder> validate(SecretParams secretParams, Class<? extends Validatable> entityClass, String entityName, String entityNameOrErrorMessagePrefix) {
        Map<CaseInsensitiveString, StringBuilder> pipelinesWithErrors = new HashMap<>();
        secretParams
                .groupBySecretConfigId()
                .forEach((secretConfigId, secretParam) -> {
                    SecretConfig secretConfig = goConfigService.getSecretConfigById(secretConfigId);
                    if (secretConfig == null) {
                        addError(pipelinesWithErrors, cis(entityName), format("%s '%s' is referring to non-existent secret config '%s'.", entityNameOrErrorMessagePrefix, entityName, secretConfigId));
                    } else if (!secretConfig.canRefer(entityClass, entityName)) {
                        addError(pipelinesWithErrors, cis(entityName), format("%s '%s' does not have permission to refer to secrets using secret config '%s'.", entityNameOrErrorMessagePrefix, entityName, secretConfigId));
                    }
                });
        return pipelinesWithErrors;
    }
}
