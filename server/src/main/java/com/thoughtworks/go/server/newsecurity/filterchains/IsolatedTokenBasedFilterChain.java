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
package com.thoughtworks.go.server.newsecurity.filterchains;

import com.thoughtworks.go.server.newsecurity.filters.DenyAllAccessFilter;
import com.thoughtworks.go.server.newsecurity.filters.IsolatedArtifactTokenFilter;
import com.thoughtworks.go.server.web.IsolatedArtifactPath;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.stereotype.Component;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.filter.CorsFilter;

@Component
public class IsolatedTokenBasedFilterChain extends FilterChainProxy {

    @Autowired
    public IsolatedTokenBasedFilterChain(IsolatedArtifactTokenFilter isolatedArtifactTokenFilter) {
        super(FilterChainBuilder.newInstance()
            .addFilterChain(HttpMethod.GET, IsolatedArtifactPath.PATTERN, allowReadingFromAnyOrigin(), isolatedArtifactTokenFilter)
            .addFilterChain("/**", allowReadingFromAnyOrigin(), new DenyAllAccessFilter())
            .build());
    }

    /**
     * Isolated pages are never the same origin as anything else, including the frames, scripts and data of their own report
     */
    private static CorsFilter allowReadingFromAnyOrigin() {
        CorsConfiguration config = new CorsConfiguration();
        config.addAllowedOrigin(CorsConfiguration.ALL);
        config.addAllowedHeader(CorsConfiguration.ALL);
        config.addAllowedMethod(HttpMethod.GET);
        return new CorsFilter(request -> config);
    }
}
