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
package com.thoughtworks.go.config;

import com.thoughtworks.go.config.commands.EntityConfigUpdateCommand;
import com.thoughtworks.go.config.update.FullConfigUpdateCommand;
import com.thoughtworks.go.config.validation.GoConfigValidity;
import com.thoughtworks.go.listener.ConfigChangedListener;
import com.thoughtworks.go.listener.EntityConfigChangedListener;
import com.thoughtworks.go.server.domain.Username;
import com.thoughtworks.go.server.service.MaintenanceModeService;
import com.thoughtworks.go.serverhealth.HealthStateType;
import com.thoughtworks.go.serverhealth.ServerHealthService;
import com.thoughtworks.go.serverhealth.ServerHealthState;
import org.jetbrains.annotations.TestOnly;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static com.thoughtworks.go.server.service.GoConfigService.INVALID_CRUISE_CONFIG_XML;
import static com.thoughtworks.go.util.ExceptionUtils.bomb;

/**
 * Understands when to reload the config file or other config source
 */
@Component
public class CachedGoConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger(CachedGoConfig.class);
    private final GoFileConfigDataSource dataSource;
    private final CachedGoPartials cachedGoPartials;
    private final GoConfigMigrator goConfigMigrator;
    private final MaintenanceModeService maintenanceModeService;
    private final ServerHealthService serverHealthService;
    private final List<ConfigChangedListener> listeners = new ArrayList<>();
    private final CompletableFuture<Void> configMigrated = new CompletableFuture<>();
    private volatile CruiseConfig currentConfig;
    private volatile CruiseConfig currentConfigForEdit;
    private volatile CruiseConfig mergedCurrentConfigForEdit;
    private volatile GoConfigHolder configHolder;
    private volatile Exception lastException;

    @Autowired
    public CachedGoConfig(ServerHealthService serverHealthService, GoFileConfigDataSource dataSource,
                          CachedGoPartials cachedGoPartials, GoConfigMigrator goConfigMigrator,
                          MaintenanceModeService maintenanceModeService) {
        this.serverHealthService = serverHealthService;
        this.dataSource = dataSource;
        this.cachedGoPartials = cachedGoPartials;
        this.goConfigMigrator = goConfigMigrator;
        this.maintenanceModeService = maintenanceModeService;
    }

    @TestOnly
    public void throwExceptionIfExists() {
        if (lastException != null) {
            throw bomb("Invalid config file", lastException);
        }
    }

    @SuppressWarnings("unused") // This method is called on a thread from Spring
    public void onTimer() {
        if (maintenanceModeService.isMaintenanceMode()) {
            LOGGER.debug("[Maintenance Mode] GoCD server is in 'maintenance' mode, skip loading cruise-config.xml");
            return;
        }

        this.forceReload();
    }

    public void forceReload() {
        LOGGER.debug("Config file (on disk) update check is in queue");
        synchronized (GoConfigWriteLock.class) {
            LOGGER.debug("Config file (on disk) update check is in progress");
            try {
                GoConfigHolder configHolder = dataSource.load();
                if (configHolder != null) {
                    saveValidConfigToCacheAndNotifyConfigChangeListeners(configHolder);
                }
            } catch (Exception e) {
                LOGGER.warn("Error loading cruise-config.xml from disk, keeping previous one", e);
                saveConfigError(e);
            }
        }
    }

    private synchronized void saveConfigError(Exception e) {
        this.lastException = e;
        ServerHealthState state = ServerHealthState.error(INVALID_CRUISE_CONFIG_XML, e.getMessage(), HealthStateType.invalidConfig());
        serverHealthService.update(state);
    }

    public CruiseConfig loadForEditing() {
        loadConfigIfNull();
        return currentConfigForEdit;
    }

    public CruiseConfig loadMergedForEditing() {
        loadConfigIfNull();
        if (mergedCurrentConfigForEdit == null) {
            // when there are no partials, just return standard config for edit
            return currentConfigForEdit;
        }
        return mergedCurrentConfigForEdit;
    }

    public CruiseConfig currentConfig() {
        if (currentConfig == null) {
            currentConfig = new BasicCruiseConfig();
        }
        return currentConfig;
    }

    public void loadConfigIfNull() {
        if (currentConfig == null || currentConfigForEdit == null || configHolder == null || (mergedCurrentConfigForEdit == null && cachedGoPartials.hasValidPartials())) {
            forceReload();
        }
    }

    public synchronized ConfigSaveState writeFullConfigWithLock(FullConfigUpdateCommand updateConfigCommand) {
        GoFileConfigDataSource.GoConfigSaveResult saveResult = dataSource.writeFullConfigWithLock(updateConfigCommand, this.configHolder);
        saveValidConfigToCacheAndNotifyConfigChangeListeners(saveResult.getConfigHolder());
        return saveResult.getConfigSaveState();
    }

    public synchronized void tryMigrateConfig() {
        // if migration fails, the migrator logs the error and shuts down the server
        GoConfigHolder goConfigHolder = goConfigMigrator.migrate();
        if (goConfigHolder != null) {
            saveValidConfigToCacheAndNotifyConfigChangeListeners(goConfigHolder);
            configMigrated.complete(null);
        }
    }

    /**
     * Blocks until config has been migrated during startup. Must not be called by the thread which migrates config,
     * including from config listeners.
     */
    public void awaitConfigMigration() {
        configMigrated.join();
    }

    public synchronized ConfigSaveState writeWithLock(UpdateConfigCommand updateConfigCommand) {
        GoFileConfigDataSource.GoConfigSaveResult saveResult = dataSource.writeWithLock(updateConfigCommand, this.configHolder);
        saveValidConfigToCacheAndNotifyConfigChangeListeners(saveResult.getConfigHolder());
        return saveResult.getConfigSaveState();
    }

    public synchronized void writeEntityWithLock(EntityConfigUpdateCommand<?> updateConfigCommand, Username currentUser) {
        EntityConfigSaveResult<?> entityConfigSaveResult = dataSource.writeEntityWithLock(updateConfigCommand, this.configHolder, currentUser);
        saveValidConfigToCacheAndNotifyEntityConfigChangeListeners(entityConfigSaveResult);
    }

    @SuppressWarnings("unchecked")
    private <T> void saveValidConfigToCacheAndNotifyEntityConfigChangeListeners(EntityConfigSaveResult<T> saveResult) {
        saveValidConfigToCache(saveResult.getConfigHolder());
        LOGGER.info("About to notify {} config listeners", saveResult.getEntityConfig().getClass().getName());

        for (ConfigChangedListener listener : listeners) {
            if (listener instanceof EntityConfigChangedListener<?> entityConfigChangedListener && entityConfigChangedListener.shouldCareAbout(saveResult.getEntityConfig())) {
                try {
                    long startTime = System.currentTimeMillis();
                    ((EntityConfigChangedListener<T>) entityConfigChangedListener).onEntityConfigChange(saveResult.getEntityConfig());
                    if (LOGGER.isDebugEnabled()) {
                        LOGGER.debug("Notifying {} took (in ms): {}", listener.getClass(), System.currentTimeMillis() - startTime);
                    }
                } catch (Exception e) {
                    LOGGER.error("failed to fire config changed event for listener: {}", listener, e);
                }
            }
        }
        LOGGER.info("Finished notifying {} config listeners", saveResult.getEntityConfig().getClass().getName());
    }

    private synchronized void saveValidConfigToCache(GoConfigHolder configHolder) {
        if (configHolder != null) {
            LOGGER.debug("[Config Save] Saving config to the cache");
            this.lastException = null;
            this.configHolder = configHolder;
            this.currentConfig = this.configHolder.config;
            this.currentConfigForEdit = this.configHolder.configForEdit;
            this.mergedCurrentConfigForEdit = configHolder.mergedConfigForEdit;
            serverHealthService.update(ServerHealthState.success(HealthStateType.invalidConfig()));
        }
    }

    private synchronized void saveValidConfigToCacheAndNotifyConfigChangeListeners(GoConfigHolder configHolder) {
        saveValidConfigToCache(configHolder);
        if (configHolder != null) {
            notifyListeners(currentConfig);
        }
    }

    public String getFileLocation() {
        return dataSource.getFileLocation();
    }

    public GoConfigValidity checkConfigFileValid() {
        Exception ex = lastException;
        if (ex != null) {
            return GoConfigValidity.invalid(ex.getMessage());
        }
        return GoConfigValidity.valid();
    }

    public synchronized void registerListener(ConfigChangedListener listener) {
        this.listeners.add(listener);
        if (currentConfig != null) {
            listener.onConfigChange(currentConfig);
        }
    }

    private synchronized void notifyListeners(CruiseConfig newCruiseConfig) {
        LOGGER.info("About to notify config listeners");
        for (ConfigChangedListener listener : listeners) {
            try {
                listener.onConfigChange(newCruiseConfig);
            } catch (Exception e) {
                LOGGER.error("Failed to fire config changed event for listener: {}", listener, e);
            }
        }
        LOGGER.info("Finished notifying all listeners");
    }

    @TestOnly
    public synchronized void clearListeners() {
        listeners.clear();
    }

    @TestOnly
    public void reloadListeners() {
        notifyListeners(currentConfig());
    }

    public GoConfigHolder loadConfigHolder() {
        return configHolder;
    }

}
