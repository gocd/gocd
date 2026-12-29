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

import com.thoughtworks.go.domain.JobIdentifier;
import com.thoughtworks.go.server.security.userdetail.GoUserPrincipal;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.session.HttpSessionDestroyedEvent;

import javax.servlet.http.HttpSession;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class IsolatedArtifactTokensTest {
    private static final Duration EXPIRY = Duration.ofMinutes(10);

    private final AtomicLong nanos = new AtomicLong();
    private final IsolatedArtifactTokens tokens = new IsolatedArtifactTokens(EXPIRY, nanos::get);
    private final GoUserPrincipal bob = new GoUserPrincipal("bob", "Bob", SessionAuthority.ROLE_USER);

    @Test
    void shouldReuseTokenForSameSessionAndJobInstance() {
        String token = tokens.issue("session", bob, job(1, "1"));

        assertThat(tokens.issue("session", new GoUserPrincipal("bob", "Bob", SessionAuthority.ROLE_USER), job(1, "1"))).isEqualTo(token);
        assertThat(tokens.issue("session", bob, job(2, "1"))).isNotEqualTo(token);
        assertThat(tokens.issue("session", bob, job(1, "2"))).isNotEqualTo(token);
        assertThat(tokens.issue("other", new GoUserPrincipal("alice", "Alice", SessionAuthority.ROLE_USER), job(1, "1"))).isNotEqualTo(token);
    }

    @Test
    void shouldExtendValidityWhenIssuedAgain() {
        String token = tokens.issue("session", bob, job(1, "1"));

        nanos.addAndGet(EXPIRY.minusMillis(1).toNanos());
        assertThat(tokens.issue("session", bob, job(1, "1"))).isEqualTo(token);

        nanos.addAndGet(EXPIRY.minusMillis(1).toNanos());
        assertThat(tokens.findUser(token)).isPresent();

        nanos.addAndGet(Duration.ofMillis(1).toNanos());
        assertThat(tokens.findUser(token)).isEmpty();
        assertThat(tokens.issue("session", bob, job(1, "1"))).isNotEqualTo(token);
    }

    @Test
    void shouldOnlyExtendValidityOfTokenForSameJob() {
        String token = tokens.issue("session", bob, job(1, "1"));

        nanos.addAndGet(EXPIRY.minusMillis(1).toNanos());
        String tokenForOtherJob = tokens.issue("session", bob, job(2, "1"));

        nanos.addAndGet(Duration.ofMillis(1).toNanos());
        assertThat(tokens.findUser(token)).isEmpty();
        assertThat(tokens.findUser(tokenForOtherJob)).isPresent();
        assertThat(tokens.issue("session", bob, job(1, "1"))).isNotEqualTo(token);
    }

    @Test
    void shouldRevokeOnlyTokensOfSessionWhichEnds() {
        HttpSession session = new MockHttpSession();
        String token = tokens.issue(session.getId(), bob, job(1, "1"));
        String tokenForOtherJob = tokens.issue(session.getId(), bob, job(2, "1"));
        String tokenForOtherSession = tokens.issue("other", bob, job(1, "1"));
        assertThat(tokenForOtherSession).isNotEqualTo(token);

        tokens.onApplicationEvent(new HttpSessionDestroyedEvent(session));

        assertThat(tokens.findUser(token)).isEmpty();
        assertThat(tokens.findUser(tokenForOtherJob)).isEmpty();
        assertThat(tokens.findUser(tokenForOtherSession)).isPresent();
    }

    private static JobIdentifier job(int pipelineCounter, String stageCounter) {
        return new JobIdentifier("up42", pipelineCounter, "label", "stage", stageCounter, "job");
    }
}
