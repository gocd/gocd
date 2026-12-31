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

import com.thoughtworks.go.config.CaseInsensitiveString;
import com.thoughtworks.go.config.CruiseConfig;
import com.thoughtworks.go.config.PipelineConfig;
import com.thoughtworks.go.domain.Pipeline;
import com.thoughtworks.go.domain.PipelineIdentifier;
import com.thoughtworks.go.domain.PipelineState;
import com.thoughtworks.go.domain.StageIdentifier;
import com.thoughtworks.go.listener.ConfigChangedListener;
import com.thoughtworks.go.listener.EntityConfigChangedListener;
import com.thoughtworks.go.server.dao.PipelineStateDao;
import com.thoughtworks.go.server.domain.PipelineLockStatusChangeListener;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static com.thoughtworks.go.config.CaseInsensitiveString.cis;

/**
 * Understands how/whether to lock/unlock a pipeline instance
 */
@Service
public class PipelineLockService implements ConfigChangedListener {
    private static final Logger LOGGER = LoggerFactory.getLogger(PipelineLockService.class);
    private final GoConfigService goConfigService;
    private final PipelineStateDao pipelineStateDao;
    private final List<PipelineLockStatusChangeListener> listeners = new CopyOnWriteArrayList<>();
    private final Set<CaseInsensitiveString> pipelinesSeenInConfig = ConcurrentHashMap.newKeySet();

    @Autowired
    public PipelineLockService(GoConfigService goConfigService, PipelineStateDao pipelineStateDao) {
        this.goConfigService = goConfigService;
        this.pipelineStateDao = pipelineStateDao;
    }

    public void initialize() {
        goConfigService.register(this);
        goConfigService.register(pipelineConfigChangedListener());
    }

    protected EntityConfigChangedListener<PipelineConfig> pipelineConfigChangedListener() {
        return new EntityConfigChangedListener<>() {
            @Override
            public void onEntityConfigChange(PipelineConfig pipelineConfig) {
                pipelinesSeenInConfig.add(pipelineConfig.name());
                for (String lockedPipeline : pipelineStateDao.lockedPipelines()) {
                    if (pipelineConfig.name().equals(cis(lockedPipeline)) && !pipelineConfig.isLockable()) {
                        unlock(lockedPipeline);
                        break;
                    }
                }
            }
        };
    }

    public void lockIfNeeded(Pipeline pipeline) {
        if (goConfigService.isLockable(pipeline.getName())) {
            pipelineStateDao.lockPipeline(pipeline, status -> {
                if (status == TransactionSynchronization.STATUS_COMMITTED) {
                    notifyListeners(PipelineLockStatusChangeListener.Event.lock(pipeline.getName()));
                }
            });
        }
    }

    public boolean isLocked(String pipelineName) {
        return lockedPipeline(pipelineName) != null;
    }

    public StageIdentifier lockedPipeline(String pipelineName) {
        PipelineState pipelineState = pipelineStateDao.pipelineStateFor(pipelineName);
        if (pipelineState != null && pipelineState.isLocked()) {
            return pipelineState.getLockedBy();
        } else {
            return null;
        }
    }

    public void unlock(String pipelineName) {
        pipelineStateDao.unlockPipeline(pipelineName, status -> {
            if (status != TransactionSynchronization.STATUS_COMMITTED) {
                return;
            }
            notifyListeners(PipelineLockStatusChangeListener.Event.unLock(pipelineName));
        });
    }

    public boolean canScheduleStageInPipeline(PipelineIdentifier pipeline) {
        if (!goConfigService.isLockable(pipeline.getName())) {
            return true;
        }
        StageIdentifier locked = lockedPipeline(pipeline.getName());
        return locked == null || locked.pipelineIdentifier().equals(pipeline);
    }

    @Override
    public void onConfigChange(CruiseConfig newCruiseConfig) {
        pipelinesSeenInConfig.addAll(newCruiseConfig.getAllPipelineNames());
        for (String lockedPipeline : pipelineStateDao.lockedPipelines()) {
            // pipelines not seen since startup may be from config repositories which have not loaded yet
            if (pipelinesSeenInConfig.contains(cis(lockedPipeline)) && !(newCruiseConfig.hasPipelineNamed(cis(lockedPipeline)) && newCruiseConfig.isPipelineLockable(lockedPipeline))) {
                unlock(lockedPipeline);
            }
        }
    }

    public void registerListener(PipelineLockStatusChangeListener lockStatusChangeListener) {
        listeners.add(lockStatusChangeListener);
    }

    private void notifyListeners(PipelineLockStatusChangeListener.Event event) {
        for (PipelineLockStatusChangeListener listener : listeners) {
            try {
                LOGGER.debug("START  Notifying listener ({}) of event: {}", listener, event);

                listener.lockStatusChanged(event);

                LOGGER.debug("FINISH Notifying listener ({}) of event: {}", listener, event);
            } catch (Exception e) {
                LOGGER.warn("Failed to notify listener ({}) of event: {}", listener, event);
            }
        }
    }
}
