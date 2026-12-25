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

import com.thoughtworks.go.util.DigestUtils;
import com.thoughtworks.go.util.SystemUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@Service
public class AgentTokenService {
    private final GoConfigService goConfigService;

    @Autowired
    public AgentTokenService(GoConfigService goConfigService) {
        this.goConfigService = goConfigService;
    }

    public String tokenFor(String uuid) {
        return DigestUtils.hmacSha256Base64(goConfigService.serverConfig().getTokenGenerationKey(), uuid);
    }

    public boolean isValid(String uuid, String token) {
        return SystemUtil.equalsSecure(tokenFor(uuid), token);
    }
}
