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
import com.thoughtworks.go.util.UriEncodingUtil;
import org.springframework.security.core.GrantedAuthority;

import java.util.Optional;

import static com.thoughtworks.go.util.ArtifactUtil.artifactPathIncludesSystemManaged;

/**
 * Allows viewing the artifacts of a single job instance, and nothing else. Only given to requests using a token from
 * {@link IsolatedArtifactTokens}. Unlike {@link SessionAuthority}, never granted to agents or held in a session.
 */
public record IsolatedArtifactsAuthority(String jobLocatorUrlSafe) implements GrantedAuthority {
    public IsolatedArtifactsAuthority(JobIdentifier job) {
        this(job.buildLocatorUrlSafe());
    }

    @Override
    public String getAuthority() {
        return "ISOLATED_ARTIFACTS";
    }

    /**
     * @return the authority if this user is restricted to viewing the artifacts of a job, which normal users are not
     */
    public static Optional<IsolatedArtifactsAuthority> of(GoUserPrincipal user) {
        return user.getAuthorities().stream()
            .filter(IsolatedArtifactsAuthority.class::isInstance)
            .map(IsolatedArtifactsAuthority.class::cast)
            .findFirst();
    }

    public boolean allows(String artifactPathUrlSafe) {
        return artifactPathUrlSafe.startsWith(jobLocatorUrlSafe + "/");
    }

    public boolean allows(String jobLocator, String filePath) {
        return jobLocatorUrlSafe.equals(UriEncodingUtil.encodePathPartial(jobLocator)) && !artifactPathIncludesSystemManaged(filePath);
    }
}
