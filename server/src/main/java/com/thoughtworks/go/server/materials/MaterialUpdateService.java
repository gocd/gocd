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
package com.thoughtworks.go.server.materials;

import com.thoughtworks.go.config.CruiseConfig;
import com.thoughtworks.go.config.GoConfigWatchList;
import com.thoughtworks.go.config.PipelineConfig;
import com.thoughtworks.go.config.materials.PluggableSCMMaterial;
import com.thoughtworks.go.config.materials.dependency.DependencyMaterial;
import com.thoughtworks.go.config.materials.git.GitMaterial;
import com.thoughtworks.go.config.materials.svn.SvnMaterial;
import com.thoughtworks.go.domain.materials.Material;
import com.thoughtworks.go.domain.materials.MaterialConfig;
import com.thoughtworks.go.listener.ConfigChangedListener;
import com.thoughtworks.go.listener.EntityConfigChangedListener;
import com.thoughtworks.go.server.domain.Username;
import com.thoughtworks.go.server.materials.postcommit.PostCommitHookImplementer;
import com.thoughtworks.go.server.materials.postcommit.PostCommitHookMaterialType;
import com.thoughtworks.go.server.materials.postcommit.PostCommitHookMaterialTypeResolver;
import com.thoughtworks.go.server.messaging.GoMessageListener;
import com.thoughtworks.go.server.messaging.GoMessageQueue;
import com.thoughtworks.go.server.perf.MDUPerformanceLogger;
import com.thoughtworks.go.server.service.GoConfigService;
import com.thoughtworks.go.server.service.MaintenanceModeService;
import com.thoughtworks.go.server.service.MaterialConfigConverter;
import com.thoughtworks.go.server.service.SecretParamResolver;
import com.thoughtworks.go.server.service.result.HttpLocalizedOperationResult;
import com.thoughtworks.go.serverhealth.HealthStateScope;
import com.thoughtworks.go.serverhealth.HealthStateType;
import com.thoughtworks.go.serverhealth.ServerHealthService;
import com.thoughtworks.go.util.MaterialFingerprintTag;
import com.thoughtworks.go.util.ProcessManager;
import com.thoughtworks.go.util.SystemEnvironment;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.TestOnly;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static com.thoughtworks.go.serverhealth.HealthStateType.general;
import static com.thoughtworks.go.serverhealth.ServerHealthState.warning;

/**
 * Understands when to send requests to update a material on the database
 */
@Service
public class MaterialUpdateService implements GoMessageListener<MaterialUpdateCompletedMessage>, ConfigChangedListener {
    public static final String POST_COMMIT_HOOK_MATERIAL_ATTRIBUTE = "post_commit_hook_material_type";
    private static final Logger LOGGER = LoggerFactory.getLogger(MaterialUpdateService.class);

    private final MaterialUpdateQueue updateQueue;
    private final ConfigMaterialUpdateQueue configUpdateQueue;
    private final DependencyMaterialUpdateQueue dependencyMaterialUpdateQueue;
    private final MaintenanceModeService maintenanceModeService;
    private final SecretParamResolver secretParamResolver;
    private final ExponentialBackoffService exponentialBackoffService;
    private final GoConfigWatchList watchList;
    private final GoConfigService goConfigService;
    private final SystemEnvironment systemEnvironment;
    private final ServerHealthService serverHealthService;

    private final ConcurrentMap<Material, Date> inProgress = new ConcurrentHashMap<>();

    private final PostCommitHookMaterialTypeResolver postCommitHookMaterialType;
    private final MDUPerformanceLogger mduPerformanceLogger;
    private final MaterialConfigConverter materialConfigConverter;
    private final Set<MaterialSource> materialSources = new HashSet<>();
    private final Set<MaterialUpdateCompleteListener> materialUpdateCompleteListeners = new CopyOnWriteArraySet<>();

    @Autowired
    public MaterialUpdateService(MaterialUpdateQueue queue, ConfigMaterialUpdateQueue configUpdateQueue,
                                 MaterialUpdateCompletedTopic completed, GoConfigWatchList watchList,
                                 GoConfigService goConfigService, SystemEnvironment systemEnvironment,
                                 ServerHealthService serverHealthService, PostCommitHookMaterialTypeResolver postCommitHookMaterialType,
                                 MDUPerformanceLogger mduPerformanceLogger, MaterialConfigConverter materialConfigConverter,
                                 DependencyMaterialUpdateQueue dependencyMaterialUpdateQueue, MaintenanceModeService maintenanceModeService,
                                 SecretParamResolver secretParamResolver, ExponentialBackoffService exponentialBackoffService) {
        this.watchList = watchList;
        this.goConfigService = goConfigService;
        this.systemEnvironment = systemEnvironment;
        this.updateQueue = queue;
        this.configUpdateQueue = configUpdateQueue;
        this.serverHealthService = serverHealthService;
        this.postCommitHookMaterialType = postCommitHookMaterialType;
        this.mduPerformanceLogger = mduPerformanceLogger;
        this.materialConfigConverter = materialConfigConverter;
        this.dependencyMaterialUpdateQueue = dependencyMaterialUpdateQueue;
        this.maintenanceModeService = maintenanceModeService;
        this.secretParamResolver = secretParamResolver;
        this.exponentialBackoffService = exponentialBackoffService;
        completed.addListener(this);
    }

    public void initialize() {
        goConfigService.register(this);
        goConfigService.register(pipelineConfigChangedListener());
    }

    public void onTimer() {
        if (maintenanceModeService.isMaintenanceMode()) {
            LOGGER.debug("[Maintenance Mode] GoCD server is in 'maintenance' mode, skip checking for MDU.");
            return;
        }

        for (MaterialSource materialSource : materialSources) {
            Set<Material> materialsForUpdate = materialSource.materialsForUpdate();
            if (LOGGER.isDebugEnabled()) {
                LOGGER.debug("[Material Update] [On Timer] materials IN-PROGRESS: {}, ALL-MATERIALS: {}", inProgress, materialsForUpdate);
            }

            for (Material material : materialsForUpdate) {
                BackOffResult backOffResult = exponentialBackoffService.shouldBackOff(material);
                if (backOffResult.shouldBackOff()) {
                    if (LOGGER.isDebugEnabled()) {
                        LOGGER.debug("[Material Update] [On Timer] Backing Off Material Update for: {}, failing since: {}, last failure time: {}, next retry will be attempted after: {}",
                            material, backOffResult.getFailureStartTime(), backOffResult.getLastFailureTime(), backOffResult.getNextRetryAttempt());
                    }
                    continue;
                }

                updateMaterial(material);
            }
        }
    }

    public void notifyMaterialsForUpdate(Username username, Map<String, String> attributes, HttpLocalizedOperationResult result) {
        if (!goConfigService.hasAdminPermission(username)) {
            result.forbidden("Unauthorized to access this API.", HealthStateType.forbidden());
            return;
        }
        if (attributes.containsKey(POST_COMMIT_HOOK_MATERIAL_ATTRIBUTE)) {
            PostCommitHookMaterialType materialType = postCommitHookMaterialType.toType(attributes.get(POST_COMMIT_HOOK_MATERIAL_ATTRIBUTE));
            if (!materialType.isKnown()) {
                result.badRequest("The request could not be understood by Go Server due to malformed syntax. The client SHOULD NOT repeat the request without modifications.");
                return;
            }
            final PostCommitHookImplementer materialTypeImplementer = materialType.getImplementer();
            final CruiseConfig cruiseConfig = goConfigService.currentCruiseConfig();
            Set<Material> allUniquePostCommitSchedulableMaterials = materialConfigConverter.toMaterials(cruiseConfig.getAllUniquePostCommitSchedulableMaterials());
            resolveSecretForSvnMaterials(allUniquePostCommitSchedulableMaterials);
            final Set<Material> prunedMaterialList = materialTypeImplementer.prune(allUniquePostCommitSchedulableMaterials, attributes);

            if (prunedMaterialList.isEmpty()) {
                result.notFound("Unable to find material. Materials must be configured not to poll for new changes before they can be used with the notification mechanism.", HealthStateType.general(HealthStateScope.GLOBAL));
                return;
            }

            for (Material material : prunedMaterialList) {
                updateMaterial(material);
            }

            result.accepted("The material is now scheduled for an update. Please check relevant pipeline(s) for status.");
        } else {
            result.badRequest("The request could not be understood by Go Server due to malformed syntax. The client SHOULD NOT repeat the request without modifications.");
        }
    }

    public boolean updateGitMaterial(String branchName, Collection<String> possibleUrls, List<String> scmNames) {
        final CruiseConfig cruiseConfig = goConfigService.currentCruiseConfig();
        Set<Material> allUniquePostCommitSchedulableMaterials = materialConfigConverter.toMaterials(cruiseConfig.getAllUniquePostCommitSchedulableMaterials());

        Predicate<Material> predicate = scmNames.isEmpty() ? new MaterialPredicate(branchName, possibleUrls) : new PluggableScmPredicate(scmNames);
        Set<Material> allGitMaterials = allUniquePostCommitSchedulableMaterials.stream().filter(predicate).collect(Collectors.toSet());

        allGitMaterials.forEach(MaterialUpdateService.this::updateMaterial);

        return !allGitMaterials.isEmpty();
    }

    public boolean updateMaterial(@NotNull MaterialConfig config) {
        return updateMaterial(materialConfigConverter.toMaterial(config));
    }

    public boolean updateMaterial(@NotNull Material material) {
        Date inProgressSince = inProgress.putIfAbsent(material, new Date());
        if (inProgressSince == null || !material.isAutoUpdate()) {
            if (LOGGER.isDebugEnabled()) {
                LOGGER.debug("[Material Update] Starting update of material {}", material);
            }
            try {
                long trackingId = mduPerformanceLogger.materialSentToUpdateQueue(material);
                queueFor(material).post(new MaterialUpdateMessage(material, trackingId));

                return true;
            } catch (RuntimeException e) {
                inProgress.remove(material);
                throw e;
            }
        } else {
            LOGGER.warn("[Material Update] Skipping update of material {} which has been in-progress since {}", material, inProgressSince);
            Duration idleTime = getProcessManager().idleTimeFor(new MaterialFingerprintTag(material.getFingerprint()));
            if (idleTime.compareTo(materialUpdateInactivityTimeout()) > 0) {
                HealthStateScope scope = HealthStateScope.forMaterialUpdate(material);
                serverHealthService.removeByScope(scope);
                serverHealthService.update(warning("Material update for " + material.getUriForDisplay() + " hung:",
                    "Material update is currently running but has not shown any activity in the last " + idleTime.toMinutes() + " minute(s). This may be hung. Details - " + material.getLongDescription(),
                    general(scope)));
            }
            return false;
        }
    }

    private void resolveSecretForSvnMaterials(Set<Material> allUniquePostCommitSchedulableMaterials) {
//      Secrets are resolved only for SvnMaterials, since only SvnMaterial prune requires resolved password.

        allUniquePostCommitSchedulableMaterials.stream()
            .filter(material -> material instanceof SvnMaterial)
            .forEach(secretParamResolver::resolve);
    }

    public void registerMaterialSources(MaterialSource materialSource) {
        this.materialSources.add(materialSource);
    }

    @Override
    public void onMessage(MaterialUpdateCompletedMessage message) {
        if (message instanceof MaterialUpdateSkippedMessage) {
            inProgress.remove(message.getMaterial());
            return;
        }

        try {
            if (LOGGER.isDebugEnabled()) {
                LOGGER.debug("[Material Update] Material update completed for material {}", message.getMaterial());
            }

            Date addedOn = inProgress.remove(message.getMaterial());
            serverHealthService.removeByScope(HealthStateScope.forMaterialUpdate(message.getMaterial()));
            if (addedOn == null) {
                LOGGER.warn("[Material Update] Material {} was not removed from those inProgress. This might result in it's pipelines not getting scheduled. in-progress: {}", message.getMaterial(), inProgress);
            }

            for (MaterialUpdateCompleteListener listener : materialUpdateCompleteListeners) {
                listener.onMaterialUpdate(message.getMaterial());
            }
        } finally {
            mduPerformanceLogger.completionMessageForMaterialReceived(message.trackingId(), message.getMaterial());
        }
    }

    @Override
    public void onConfigChange(CruiseConfig newCruiseConfig) {
        Set<HealthStateScope> materialScopes = toHealthStateScopes(newCruiseConfig.getAllUniqueMaterials());
        serverHealthService.removeByScopeMatcher(scope -> scope.isForMaterial() && !materialScopes.contains(scope));
    }

    protected EntityConfigChangedListener<PipelineConfig> pipelineConfigChangedListener() {
        final MaterialUpdateService self = this;
        return new EntityConfigChangedListener<>() {
            @Override
            public void onEntityConfigChange(PipelineConfig pipelineConfig) {
                self.onConfigChange(goConfigService.getCurrentConfig());
            }
        };
    }

    private Set<HealthStateScope> toHealthStateScopes(Set<MaterialConfig> materialConfigs) {
        Set<HealthStateScope> scopes = new HashSet<>();
        for (MaterialConfig materialConfig : materialConfigs) {
            scopes.add(HealthStateScope.forMaterialConfig(materialConfig));
        }
        return scopes;
    }

    private boolean isConfigMaterial(Material material) {
        return watchList.hasConfigRepoWithFingerprint(material.getFingerprint());
    }

    private Duration materialUpdateInactivityTimeout() {
        return Duration.ofMinutes(systemEnvironment.get(SystemEnvironment.MATERIAL_UPDATE_INACTIVE_TIMEOUT_IN_MINUTES));
    }

    private GoMessageQueue<MaterialUpdateMessage> queueFor(Material material) {
        if (isConfigMaterial(material)) {
            return configUpdateQueue;
        }

        return material instanceof DependencyMaterial ? dependencyMaterialUpdateQueue : updateQueue;
    }

    ProcessManager getProcessManager() {
        return ProcessManager.getInstance();
    }

    public boolean isInProgress(Material material) {
        for (Material m : this.inProgress.keySet()) {
            if (m.isSameFlyweight(material)) {
                return true;
            }
        }
        return false;
    }

    @TestOnly
    public boolean anyUpdatesInProgress() {
        return !inProgress.isEmpty();
    }

    public void registerMaterialUpdateCompleteListener(MaterialUpdateCompleteListener materialUpdateCompleteListener) {
        this.materialUpdateCompleteListeners.add(materialUpdateCompleteListener);
    }

    @TestOnly
    public void removeMaterialUpdateCompleteListener(MaterialUpdateCompleteListener materialUpdateCompleteListener) {
        this.materialUpdateCompleteListeners.remove(materialUpdateCompleteListener);
    }

    private static class MaterialPredicate implements Predicate<Material> {
        private final String branchName;
        private final Set<String> possibleUrls;

        public MaterialPredicate(String branchName, Collection<String> possibleUrls) {
            this.branchName = branchName;
            this.possibleUrls = new HashSet<>(possibleUrls);
        }

        @Override
        public boolean test(Material material) {
            return material instanceof GitMaterial gitMaterial &&
                gitMaterial.getBranch().equals(branchName) &&
                possibleUrls.contains(gitMaterial.getUrlArgument().withoutCredentials());
        }
    }

    private record PluggableScmPredicate(List<String> scmNames) implements Predicate<Material> {

        @Override
        public boolean test(Material material) {
            return material instanceof PluggableSCMMaterial pluggableSCMMaterial &&
                scmNames.contains(pluggableSCMMaterial.getScmConfig().getName());
        }
    }
}
