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
package com.thoughtworks.go.server.dao;

import com.github.benmanes.caffeine.cache.Cache;
import com.rits.cloning.Cloner;
import com.thoughtworks.go.config.elastic.ClusterProfile;
import com.thoughtworks.go.config.elastic.ElasticProfile;
import com.thoughtworks.go.domain.*;
import com.thoughtworks.go.server.caching.CacheKeyGenerator;
import com.thoughtworks.go.server.caching.GoCache;
import com.thoughtworks.go.server.caching.LazyCache;
import com.thoughtworks.go.server.domain.JobStatusListener;
import com.thoughtworks.go.server.persistence.ArtifactPlanRepository;
import com.thoughtworks.go.server.persistence.ResourceRepository;
import com.thoughtworks.go.server.service.JobInstanceService;
import com.thoughtworks.go.server.transaction.SqlMapClientDaoSupport;
import com.thoughtworks.go.server.transaction.TransactionSynchronizationManager;
import com.thoughtworks.go.server.transaction.TransactionTemplate;
import com.thoughtworks.go.server.ui.SortOrder;
import com.thoughtworks.go.util.ClonerFactory;
import net.sf.ehcache.CacheManager;
import net.sf.ehcache.Ehcache;
import net.sf.ehcache.config.CacheConfiguration;
import net.sf.ehcache.config.Configuration;
import net.sf.ehcache.config.PersistenceConfiguration;
import net.sf.ehcache.store.MemoryStoreEvictionPolicy;
import org.apache.ibatis.session.SqlSessionFactory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataRetrievalFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionSynchronizationAdapter;

import javax.annotation.PreDestroy;
import java.util.*;

import static com.thoughtworks.go.server.dao.NullableMaps.nullableMapOf;

@Component
public class JobInstanceSqlMapDao extends SqlMapClientDaoSupport implements JobInstanceDao, JobStatusListener {
    private static final Logger LOG = LoggerFactory.getLogger(JobInstanceSqlMapDao.class);
    private final LazyCache latestCompletedCache;
    private final CacheKeyGenerator cacheKeyGenerator;
    private final Cache<JobInstance.BuildDurationKey, ?> buildDurationCache;
    private final TransactionSynchronizationManager transactionSynchronizationManager;
    private final TransactionTemplate transactionTemplate;
    private final EnvironmentVariableDao environmentVariableDao;
    private final JobAgentMetadataDao jobAgentMetadataDao;
    private final Cloner cloner = ClonerFactory.instance();
    private final ResourceRepository resourceRepository;
    private final ArtifactPlanRepository artifactPlanRepository;

    @Autowired
    public JobInstanceSqlMapDao(EnvironmentVariableDao environmentVariableDao,
                                GoCache goCache,
                                TransactionTemplate transactionTemplate,
                                SqlSessionFactory sqlSessionFactory,
                                @Qualifier("buildDurationCache") Cache<JobInstance.BuildDurationKey, ?> buildDurationCache,
                                TransactionSynchronizationManager transactionSynchronizationManager,
                                ResourceRepository resourceRepository,
                                ArtifactPlanRepository artifactPlanRepository,
                                JobAgentMetadataDao jobAgentMetadataDao) {
        super(goCache, sqlSessionFactory);
        this.environmentVariableDao = environmentVariableDao;
        this.transactionTemplate = transactionTemplate;
        this.buildDurationCache = buildDurationCache;
        this.transactionSynchronizationManager = transactionSynchronizationManager;
        this.resourceRepository = resourceRepository;
        this.artifactPlanRepository = artifactPlanRepository;
        this.jobAgentMetadataDao = jobAgentMetadataDao;
        this.cacheKeyGenerator = new CacheKeyGenerator(getClass());
        this.latestCompletedCache = new LazyCache(createCacheIfRequired(getClass().getName()), transactionSynchronizationManager);
    }

    private static Ehcache createCacheIfRequired(String cacheName) {
        final CacheManager instance = CacheManager.newInstance(new Configuration().name(cacheName));
        synchronized (instance) {
            if (!instance.cacheExists(cacheName)) {
                instance.addCache(new net.sf.ehcache.Cache(cacheConfiguration(cacheName)));
            }
            return instance.getCache(cacheName);
        }
    }

    private static CacheConfiguration cacheConfiguration(String cacheName) {
        return new CacheConfiguration(cacheName, 1024)
            .memoryStoreEvictionPolicy(MemoryStoreEvictionPolicy.LRU)
            .persistence(new PersistenceConfiguration().strategy(PersistenceConfiguration.Strategy.NONE));
    }


    @Override
    public @NotNull JobInstance buildByIdWithTransitions(long buildInstanceId) {
        String cacheKey = cacheKeyForJobInstanceWithTransitions(buildInstanceId);
        synchronized (cacheKey) {
            JobInstance instance = goCache.get(cacheKey);
            if (instance == null) {
                instance = job(buildInstanceId, "buildByIdWithTransitions");
                goCache.put(cacheKey, instance);
            }
            return cloner.deepClone(instance);
        }
    }

    @VisibleForTesting
    String cacheKeyForJobInstanceWithTransitions(long jobId) {
        return cacheKeyGenerator.generate("jobInstanceWithTransitionIds", jobId);
    }

    @Override
    public @NotNull JobInstance buildById(long buildId) {
        return job(buildId, "buildById");
    }

    private @NotNull JobInstance job(long buildId, String queryName) {
        JobInstance instance = getSqlMapClientTemplate().queryForObject(queryName, buildId);
        if (instance == null) {
            throw new DataRetrievalFailureException("Could not load build with id " + buildId);
        }
        if (instance.getIdentifier() == null) {
            throw new RuntimeException("Identifier must not be null!");
        }
        return instance;
    }

    @Override
    public JobInstance mostRecentJobWithTransitions(JobIdentifier job) {
        return Optional.ofNullable(findOriginalJobIdentifier(job.getStageIdentifier(), job.getBuildName()))
            .map(JobIdentifier::getBuildId)
            .map(this::buildByIdWithTransitions)
            .orElse(NullJobInstance.NAMELESS);
    }

    @Override
    public JobInstance save(long stageId, JobInstance jobInstance) {
        jobInstance.setStageId(stageId);
        transactionTemplate.execute((TransactionCallback<JobInstance>) status -> {
            latestCompletedCache.flushOnCommit();
            getSqlMapClientTemplate().insert("insertBuild", jobInstance);
            return null;
        });

        updateStateAndResult(jobInstance);

        JobPlan plan = jobInstance.getPlan();
        if (plan != null) {
            save(jobInstance.getId(), plan);
        }
        return jobInstance;

    }

    @Override
    public void save(long jobId, JobPlan jobPlan) {
        for (Resource resource : jobPlan.getResources()) {
            resourceRepository.saveCopyOf(jobId, resource);
        }
        for (ArtifactPlan artifactPlan : jobPlan.getArtifactPlans()) {
            artifactPlanRepository.saveCopyOf(jobId, artifactPlan);
        }
        environmentVariableDao.save(jobId, EnvironmentVariableType.Job, jobPlan.getVariables());

        if (jobPlan.requiresElasticAgent()) {
            ElasticProfile elasticProfile = jobPlan.getElasticProfile();
            ClusterProfile clusterProfile = jobPlan.getClusterProfile();

            jobAgentMetadataDao.save(new JobAgentMetadata(jobId, elasticProfile, clusterProfile));
        }
    }

    @Override
    public @NotNull JobPlan loadPlan(long jobId) {
        DefaultJobPlan plan = getSqlMapClientTemplate().queryForObject("select-job-plan", jobId);
        if (plan == null) {
            throw new DataRetrievalFailureException("Could not load job plan with id " + jobId);
        }
        loadJobPlanAssociatedEntities(plan);
        return plan;
    }

    private void loadJobPlanAssociatedEntities(DefaultJobPlan plan) {
        plan.setArtifactPlans(artifactPlanRepository.findByBuildId(plan.getJobId()));
        plan.setResources(resourceRepository.findByBuildId(plan.getJobId()));
        plan.setVariables(environmentVariableDao.load(plan.getJobId(), EnvironmentVariableType.Job));
        plan.setTriggerVariables(environmentVariableDao.load(plan.getPipelineId(), EnvironmentVariableType.Trigger));
        JobAgentMetadata jobAgentMetadata = jobAgentMetadataDao.load(plan.getJobId());
        if (jobAgentMetadata != null) {
            plan.setElasticProfile(jobAgentMetadata.elasticProfile());
            plan.setClusterProfile(jobAgentMetadata.clusterProfile());
        }
    }

    //delete all job plan associated entities on job completion
    //this will be called from Job Status Listener when Job is completed.
    public void deleteJobPlanAssociatedEntities(JobInstance job) {
        JobPlan jobPlan = loadPlan(job.getId());
        environmentVariableDao.deleteAll(jobPlan.getVariables());
        artifactPlanRepository.deleteAll(jobPlan.getArtifactPlansOfType(ArtifactPlanType.file));
        resourceRepository.deleteAll(jobPlan.getResources());
        if (jobPlan.requiresElasticAgent()) {
            jobAgentMetadataDao.delete(jobAgentMetadataDao.load(jobPlan.getJobId()));
        }
    }

    @Override
    public @Nullable JobIdentifier findOriginalJobIdentifier(StageIdentifier stageIdentifier, String jobName) {
        String key = cacheKeyForOriginalJobIdentifier(stageIdentifier, jobName);

        JobIdentifier jobId = goCache.get(key);
        if (jobId == null) {
            synchronized (key) {
                jobId = goCache.get(key);
                if (jobId == null) {
                    Map<String, Object> params = nullableMapOf(
                        "pipelineName", stageIdentifier.getPipelineName(),
                        "pipelineCounter", stageIdentifier.getPipelineCounter(),
                        "stageName", stageIdentifier.getStageName(),
                        "stageCounter", Integer.valueOf(stageIdentifier.getStageCounter()),
                        "jobName", jobName);

                    jobId = getSqlMapClientTemplate().queryForObject("findJobId", params);

                    goCache.put(key, jobId);
                }
            }
        }

        return jobId == null ? null : new JobIdentifier(jobId);
    }

    @VisibleForTesting
    String cacheKeyForOriginalJobIdentifier(StageIdentifier stageIdentifier, String jobName) {
        return cacheKeyGenerator.generate("originalJobIdentifier", stageIdentifier.getPipelineName(),
            stageIdentifier.getPipelineLabel().toLowerCase(), String.valueOf(stageIdentifier.getPipelineCounter()),
            stageIdentifier.getStageName().toLowerCase(),
            stageIdentifier.getStageCounter().toLowerCase(), jobName.toLowerCase());
    }

    @Override
    public List<JobInstance> getRunningJobs() {
        return getSqlMapClientTemplate().queryForList("getRunningJobs");
    }

    @Override
    public List<JobInstance> completedJobsOnAgent(String uuid,
                                                  JobInstanceService.JobHistoryColumns jobHistoryColumns,
                                                  SortOrder order,
                                                  int offset,
                                                  int limit) {
        Map<String, Object> params = nullableMapOf(
            "uuid", uuid,
            "offset", offset,
            "limit", limit,
            "column", jobHistoryColumns.getColumnName(),
            "order", order.toString());
        return getSqlMapClientTemplate().queryForList("completedJobsOnAgent", params);
    }

    @Override
    public int totalCompletedJobsOnAgent(String uuid) {
        return getSqlMapClientTemplate().queryForObject("totalCompletedJobsOnAgent", nullableMapOf("uuid", uuid));
    }

    @Override
    public boolean isJobCompleted(JobIdentifier jobIdentifier) {
        return mostRecentJobWithTransitions(jobIdentifier).isCompleted();
    }

    @Override
    public JobInstance updateAssignedInfo(final JobInstance jobInstance) {
        return transactionTemplate.execute(status -> {
            getSqlMapClientTemplate().update("updateAssignedInfo", jobInstance);
            updateStateAndResult(jobInstance);
            return jobInstance;
        });
    }

    @Override
    public JobInstance updateStateAndResult(final JobInstance jobInstance) {
        return transactionTemplate.execute(status -> {
            transactionSynchronizationManager.registerSynchronization(new TransactionSynchronizationAdapter() {
                @Override
                public void afterCommit() {
                    // Methods not extracted in order to make synchronization visible.
                    synchronized (cacheKeyForJobPlan(jobInstance.getId())) {
                        removeCachedJobPlan(jobInstance);
                    }
                    synchronized (cacheKeyForActiveJobIds()) {
                        goCache.remove(cacheKeyForActiveJobIds());
                    }
                    String activeJobKey = cacheKeyForActiveJob(jobInstance.getId());
                    synchronized (activeJobKey) {
                        goCache.remove(activeJobKey);
                    }
                    removeCachedJobInstance(jobInstance);
                }
            });
            logIfJobIsCompleted(jobInstance);
            updateStatus(jobInstance);
            updateResult(jobInstance);
            return jobInstance;
        });

    }

    private void removeCachedJobInstance(JobInstance jobInstance) {
        String cacheKeyOfJob = cacheKeyForJobInstanceWithTransitions(jobInstance.getId());
        synchronized (cacheKeyOfJob) {
            goCache.remove(cacheKeyOfJob);
        }
    }

    private void removeCachedJobPlan(JobInstance jobInstance) {
        goCache.remove(cacheKeyForJobPlan(jobInstance.getId()));
    }

    // TODO: (ketan) do we really need to reload the current state from DB?
    private void logIfJobIsCompleted(JobInstance jobInstance) {
        JobState currentState = getCurrentState(jobInstance.getId());
        if (currentState.isCompleted() && !jobInstance.isCopy()) {
            String message = String.format(
                "State change for a completed Job is not allowed. Job %s is currently State=%s, Result=%s",
                jobInstance.getIdentifier(), jobInstance.getState(), jobInstance.getResult());
            LOG.warn(message, new Exception().fillInStackTrace());
        }
    }

    private JobState getCurrentState(long jobId) {
        String state = getSqlMapClientTemplate().queryForObject("currentJobState", jobId);
        if (state == null) {
            return JobState.Unknown;
        }
        return JobState.valueOf(state);
    }

    private void updateStatus(JobInstance jobInstance) {
        transactionTemplate.execute(status -> {
            latestCompletedCache.flushOnCommit();
            getSqlMapClientTemplate().update("updateStatus", jobInstance);
            return null;
        });
        saveTransitions(jobInstance);
    }

    private void updateResult(JobInstance job) {
        transactionTemplate.execute(status -> {
            latestCompletedCache.flushOnCommit();
            getSqlMapClientTemplate().update("updateResult", job);
            return null;
        });
    }

    @Override
    public void ignore(JobInstance job) {
        transactionTemplate.execute(status -> {
            latestCompletedCache.flushOnCommit();
            getSqlMapClientTemplate().update("ignoreBuildById", job.getId());
            return null;
        });
        deleteJobPlanAssociatedEntities(job);
    }


    @Override
    public JobInstances latestCompletedJobs(String pipelineName, String stageName, String jobConfigName, int count) {
        String cacheKey = cacheKeyForLatestCompletedJobs(pipelineName, stageName, jobConfigName, count);
        return latestCompletedCache.get(cacheKey, () -> {
            Map<String, Object> params = new HashMap<>();
            params.put("pipelineName", pipelineName);
            params.put("stageName", stageName);
            params.put("jobConfigName", jobConfigName);
            params.put("count", count);
            List<JobInstance> results =
                getSqlMapClientTemplate().queryForList("latestCompletedJobs", params);

            return new JobInstances(results);
        });
    }

    @VisibleForTesting
    String cacheKeyForLatestCompletedJobs(String pipelineName,
                                          String stageName,
                                          String jobConfigName,
                                          int count) {
        return cacheKeyGenerator.generate("latestCompletedJobs", pipelineName.toLowerCase(), stageName.toLowerCase(), jobConfigName.toLowerCase(), count);
    }

    @Override
    public List<JobPlan> orderedScheduledBuilds() {
        List<Long> jobIds = getSqlMapClientTemplate().queryForList("scheduledPlanIds");

        List<JobPlan> plans = new ArrayList<>();
        for (Long jobId : jobIds) {
            String cacheKey = cacheKeyForJobPlan(jobId);
            synchronized (cacheKey) {
                JobPlan jobPlan = goCache.get(cacheKey);
                if (jobPlan == null) {
                    jobPlan = _loadJobPlan(jobId);
                }
                if (jobPlan != null) {
                    jobPlan = cloner.deepClone(jobPlan);
                    goCache.put(cacheKey, jobPlan);
                    plans.add(jobPlan);
                }
            }
        }
        return plans;
    }

    private JobPlan _loadJobPlan(Long jobId) {
        DefaultJobPlan jobPlan = getSqlMapClientTemplate().queryForObject("scheduledPlan", nullableMapOf("id", jobId));
        if (jobPlan == null) {
            return null;
        }
        loadJobPlanAssociatedEntities(jobPlan);
        return jobPlan;
    }

    @VisibleForTesting
    String cacheKeyForJobPlan(long jobId) {
        return cacheKeyGenerator.generate("jobPlan", jobId);
    }

    @VisibleForTesting
    String cacheKeyForActiveJob(long jobId) {
        return cacheKeyGenerator.generate("activeJob", jobId);
    }

    @VisibleForTesting
    String cacheKeyForActiveJobIds() {
        return cacheKeyGenerator.generate("activeJobIds");
    }

    @Override
    public JobInstance getLatestInProgressBuildByAgentUuid(String uuid) {
        return getSqlMapClientTemplate().queryForObject("getLatestInProgressBuildOnAgent",
            uuid);
    }

    @Override
    public JobInstances findHungJobs(List<String> liveAgentIdList) {
        List<JobInstance> list = getSqlMapClientTemplate().queryForList("getHungJobs", nullableMapOf("liveAgentIdList", liveAgentIdList));
        return new JobInstances(list);
    }

    private void saveTransitions(JobInstance jobInstance) {
        for (JobStateTransition transition : jobInstance.getTransitions()) {
            if (!transition.hasId()) {
                saveTransition(jobInstance, transition);
            }
        }
        if (jobInstance.getIdentifier() != null) {
            buildDurationCache.invalidate(jobInstance.toBuildDurationKey());
        }
    }

    private void saveTransition(JobInstance jobInstance, JobStateTransition transition) {
        transition.setJobId(jobInstance.getId());
        transition.setStageId(jobInstance.getStageId());
        getSqlMapClientTemplate().insert("insertTransition", transition);
    }

    @Override
    public void jobStatusChanged(final JobInstance job) {
        if (job.isRescheduled()) {
            goCache.remove(cacheKeyForOriginalJobIdentifier(job.getIdentifier().getStageIdentifier(), job.getName()));
        }
    }

    @Override
    public PipelineRunIdInfo getOldestAndLatestJobInstanceId(String pipelineName, String stageName, String jobConfigName) {
        Map<String, Object> params = nullableMapOf(
            "pipelineName", pipelineName,
            "stageName", stageName,
            "jobConfigName", jobConfigName);
        return getSqlMapClientTemplate().queryForObject("getOldestAndLatestJobRun", params);
    }

    @Override
    public JobInstances findDetailedJobHistoryViaCursor(String pipelineName, String stageName, String jobConfigName, FeedModifier feedModifier, long cursor, int pageSize) {
        String cacheKey = cacheKeyForFindDetailedJobHistoryViaCursor(pipelineName, stageName, jobConfigName, feedModifier.suffix(), cursor, pageSize);
        return latestCompletedCache.get(cacheKey, () -> {
            Map<String, Object> params = new HashMap<>();
            params.put("pipelineName", pipelineName);
            params.put("stageName", stageName);
            params.put("jobConfigName", jobConfigName);
            params.put("cursor", cursor);
            params.put("count", pageSize);
            params.put("suffix", feedModifier.suffix());

            List<JobInstance> results = getSqlMapClientTemplate().queryForList("getJobHistoryViaCursor", params);

            return new JobInstances(results);
        });
    }

    @VisibleForTesting
    String cacheKeyForFindDetailedJobHistoryViaCursor(String pipelineName, String stageName, String jobConfigName, String suffix, long cursor, int pageSize) {
        return cacheKeyGenerator.generate("findDetailedJobHistoryViaCursor", pipelineName.toLowerCase(), stageName.toLowerCase(), jobConfigName.toLowerCase(), suffix, cursor, pageSize);
    }

    @PreDestroy
    public void destroy() {
        buildDurationCache.invalidateAll();
        latestCompletedCache.destroy();
    }
}
