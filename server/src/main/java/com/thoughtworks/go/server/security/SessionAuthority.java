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


import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.Arrays;
import java.util.Set;

public enum SessionAuthority {
    ROLE_SUPER_ADMIN,
    ROLE_GROUP_ADMIN,
    ROLE_ANONYMOUS,
    ROLE_USER,
    ROLE_TEMPLATE_ADMIN,
    ROLE_TEMPLATE_VIEW,
    ROLE_AGENT;

    public static final Set<GrantedAuthority> ALL_USER_GRANTED_AUTHORITIES = Set.of(Arrays.stream(values())
        .filter(authority -> !authority.equals(ROLE_AGENT))
        .map(SessionAuthority::asAuthority)
        .toArray(GrantedAuthority[]::new));

    private final GrantedAuthority authority;

    SessionAuthority() {
        this.authority = new SimpleGrantedAuthority(this.toString());
    }

    public GrantedAuthority asAuthority() {
        return authority;
    }
}
