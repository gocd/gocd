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

import com.google.gson.annotations.Expose;
import com.thoughtworks.go.config.Agent;
import com.thoughtworks.go.domain.AgentRuntimeStatus;
import com.thoughtworks.go.remote.AgentIdentifier;

import java.io.Serializable;
import java.util.Objects;
import java.util.function.Supplier;

import static com.thoughtworks.go.util.ExceptionUtils.bombUnless;
import static java.lang.String.format;

public class ElasticAgentRuntimeInfo extends AgentRuntimeInfo implements Serializable {
    @Expose
    private final String elasticAgentId;
    @Expose
    private final String elasticPluginId;

    private ElasticAgentRuntimeInfo(AgentRuntimeInfo runtimeInfo, String elasticAgentId, String elasticPluginId) {
        this(runtimeInfo.getIdentifier(),
                runtimeInfo.getRuntimeStatus(),
                runtimeInfo.getLocation(),
                runtimeInfo.getCookie(),
                elasticAgentId,
                elasticPluginId);
        this.setOperatingSystem(runtimeInfo.getOperatingSystem());
        this.setUsableSpace(runtimeInfo.getUsableSpace());
    }

    public ElasticAgentRuntimeInfo(AgentIdentifier identifier, AgentRuntimeStatus runtimeStatus, String location, String cookie, String elasticAgentId, String elasticPluginId) {
        super(identifier, runtimeStatus, location, cookie);
        this.elasticAgentId = elasticAgentId;
        this.elasticPluginId = elasticPluginId;
    }

    public static ElasticAgentRuntimeInfo fromAgent(AgentIdentifier identifier, AgentRuntimeStatus runtimeStatus,
                                                    String workingDir, String elasticAgentId, String pluginId,
                                                    String agentBootstrapperVersion, String agentVersion, Supplier<String> operatingSystemNameSupplier) {
        ElasticAgentRuntimeInfo runtimeInfo = new ElasticAgentRuntimeInfo(identifier, runtimeStatus, workingDir, null, elasticAgentId, pluginId);
        return (ElasticAgentRuntimeInfo) runtimeInfo
                .refreshOperatingSystem(operatingSystemNameSupplier)
                .refreshUsableSpace()
                .updateBootstrapperVersion(agentBootstrapperVersion)
                .updateAgentVersion(agentVersion);
    }

    @Override
    public void precheckUpdate(AgentRuntimeInfo newRuntimeInfo) {
        bombUnless(newRuntimeInfo instanceof ElasticAgentRuntimeInfo other &&
                Objects.equals(elasticAgentId, other.elasticAgentId) &&
                Objects.equals(elasticPluginId, other.elasticPluginId),
            () -> format("Agent [%s] has different elastic identifiers to those it registered with", newRuntimeInfo.agentInfoDebugString()));
    }

    @Override
    public Agent agent() {
        Agent agent = super.agent();
        agent.setElasticAgentId(elasticAgentId);
        agent.setElasticPluginId(elasticPluginId);
        return agent;
    }

    @Override
    public boolean isElastic() {
        return true;
    }

    public String getElasticAgentId() {
        return elasticAgentId;
    }

    public String getElasticPluginId() {
        return elasticPluginId;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        if (!super.equals(o)) {
            return false;
        }
        ElasticAgentRuntimeInfo that = (ElasticAgentRuntimeInfo) o;
        return Objects.equals(elasticAgentId, that.elasticAgentId) &&
            Objects.equals(elasticPluginId, that.elasticPluginId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), elasticAgentId, elasticPluginId);
    }

    public static AgentRuntimeInfo fromServer(AgentRuntimeInfo agentRuntimeInfo, String elasticAgentId, String elasticPluginId) {
        return new ElasticAgentRuntimeInfo(agentRuntimeInfo, elasticAgentId, elasticPluginId);
    }
}
