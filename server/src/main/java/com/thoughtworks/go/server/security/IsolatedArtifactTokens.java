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
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ConcurrentMap;

/**
 * Short-lived tokens allowing isolated (sandboxed) HTML artifacts, which browsers do not send session cookies for,
 * to load other artifacts of the same job on behalf of the user who opened them.
 */
@Component
public class IsolatedArtifactTokens {
    private final ConcurrentMap<String, GoUserPrincipal> tokenToUser;
    private final ConcurrentMap<GoUserPrincipal, String> userToToken;

    @Autowired
    public IsolatedArtifactTokens(SystemEnvironment systemEnvironment) {
        this(Duration.ofMillis(systemEnvironment.get(SystemEnvironment.ARTIFACT_ISOLATION_TOKEN_EXPIRY_IN_MILLIS)), Ticker.systemTicker());
    }

    IsolatedArtifactTokens(Duration expiry, Ticker ticker) {
        Caffeine<Object, Object> cacheBuilder = Caffeine.newBuilder().ticker(ticker).expireAfterWrite(expiry).maximumSize(10_000);
        tokenToUser = cacheBuilder.<String, GoUserPrincipal>build().asMap();
        userToToken = cacheBuilder.<GoUserPrincipal, String>build().asMap();
    }

    /**
     * @return a token valid from now until the expiry, which is the same as any still valid for this user and job
     */
    public String issue(GoUserPrincipal user, JobIdentifier job) {
        GoUserPrincipal restrictedUser = new GoUserPrincipal(user.getUsername(), user.getDisplayName(), new IsolatedArtifactsAuthority(job));
        String token = getOrCreateToken(restrictedUser);
        tokenToUser.put(token, restrictedUser);
        return token;
    }

    private String getOrCreateToken(GoUserPrincipal restrictedUser) {
        return userToToken.compute(restrictedUser, (user, existing) -> existing == null ? CryptoUtils.secureRandomHex(16) : existing);
    }

    public Optional<GoUserPrincipal> findUser(String token) {
        return Optional.ofNullable(tokenToUser.get(token));
    }
}
