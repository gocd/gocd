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

import com.thoughtworks.go.config.ServerConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AgentTokenServiceTest {
    private static final String TOKEN = "u+kX8SzhBHMaKykdhQqKIlQ/sR15Wypi3KEBVZPPpzE=";
    private AgentTokenService agentTokenService;

    @BeforeEach
    void setUp() {
        ServerConfig serverConfig = mock(ServerConfig.class);
        when(serverConfig.getTokenGenerationKey()).thenReturn("token-generation-key");
        GoConfigService goConfigService = mock(GoConfigService.class);
        when(goConfigService.serverConfig()).thenReturn(serverConfig);
        agentTokenService = new AgentTokenService(goConfigService);
    }

    @Test
    void shouldGenerateTokenFromUuidAndTokenGenerationKey() {
        assertThat(agentTokenService.tokenFor("agent-uuid")).isEqualTo(TOKEN);
    }

    @Test
    void shouldOnlyAcceptTokenOfSameAgent() {
        assertThat(agentTokenService.isValid("agent-uuid", TOKEN)).isTrue();
        assertThat(agentTokenService.isValid("other-uuid", TOKEN)).isFalse();
        assertThat(agentTokenService.isValid("agent-uuid", "bad-token")).isFalse();
    }
}
