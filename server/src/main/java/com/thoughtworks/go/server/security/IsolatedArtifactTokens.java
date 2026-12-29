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
package com.thoughtworks.go.server.security;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import com.thoughtworks.go.domain.JobIdentifier;
import com.thoughtworks.go.server.security.userdetail.GoUserPrincipal;
import com.thoughtworks.go.util.CryptoUtils;
import com.thoughtworks.go.util.SystemEnvironment;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationListener;
import org.springframework.security.core.session.SessionDestroyedEvent;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Short-lived tokens allowing isolated (sandboxed) HTML artifacts, which browsers do not send session cookies for,
 * to load other artifacts of the same job on behalf of the user who opened them. Revoked when the user's session ends.
 */
@Component
public class IsolatedArtifactTokens implements ApplicationListener<SessionDestroyedEvent> {
    private final ConcurrentMap<String, Viewer> tokenToViewer;
    private final ConcurrentMap<String, Map<IsolatedArtifactsAuthority, String>> sessionToTokensByJob;

    private record Viewer(String sessionId, GoUserPrincipal restrictedUser) {
    }

    @Autowired
    public IsolatedArtifactTokens(SystemEnvironment systemEnvironment) {
        this(Duration.ofMillis(systemEnvironment.get(SystemEnvironment.ARTIFACT_ISOLATION_TOKEN_EXPIRY_IN_MILLIS)), Ticker.systemTicker());
    }

    IsolatedArtifactTokens(Duration expiry, Ticker ticker) {
        tokenToViewer = Caffeine.newBuilder().ticker(ticker).maximumSize(10_000).expireAfterWrite(expiry).<String, Viewer>build().asMap();
        sessionToTokensByJob = Caffeine.newBuilder().ticker(ticker).maximumSize(10_000).expireAfterAccess(expiry).<String, Map<IsolatedArtifactsAuthority, String>>build().asMap();
    }

    /**
     * @return a token valid from now until the expiry, which is the same as any still valid for this session and job
     */
    public String issue(String sessionId, GoUserPrincipal user, JobIdentifier job) {
        IsolatedArtifactsAuthority jobArtifacts = new IsolatedArtifactsAuthority(job);
        GoUserPrincipal restrictedUser = new GoUserPrincipal(user.getUsername(), user.getDisplayName(), jobArtifacts);
        String token = sessionToTokensByJob
            .computeIfAbsent(sessionId, id -> new ConcurrentHashMap<>())
            .compute(jobArtifacts, (j, existing) -> existing != null && tokenToViewer.containsKey(existing) ? existing : CryptoUtils.secureRandomHex(16));
        tokenToViewer.put(token, new Viewer(sessionId, restrictedUser));
        return token;
    }

    public Optional<GoUserPrincipal> findUser(String token) {
        return Optional.ofNullable(tokenToViewer.get(token))
            .filter(viewer -> sessionToTokensByJob.containsKey(viewer.sessionId()))
            .map(Viewer::restrictedUser);
    }

    @Override
    public void onApplicationEvent(SessionDestroyedEvent event) {
        sessionToTokensByJob.remove(event.getId());
    }
}
