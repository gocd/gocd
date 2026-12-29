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
package com.thoughtworks.go.server.security.userdetail;

import com.thoughtworks.go.server.domain.Username;
import com.thoughtworks.go.server.security.SessionAuthority;
import org.apache.commons.collections4.SetUtils;
import org.springframework.security.core.GrantedAuthority;

import java.util.Objects;
import java.util.Set;

public class GoUserPrincipal {
    private final Set<GrantedAuthority> authorities;

    private final String displayName;
    private final Username username;

    public static GoUserPrincipal forAgent(String uuid) {
        return new GoUserPrincipal("_go_agent_" + uuid, "", SessionAuthority.ROLE_AGENT.asAuthority());
    }

    public GoUserPrincipal(String username, String displayName, GrantedAuthority... authorities) {
        this(username, displayName, SetUtils.hashSet(authorities));
    }

    public GoUserPrincipal(String username, String displayName, Set<GrantedAuthority> authorities) {
        this.username = new Username(username, displayName);
        this.authorities = authorities;
        this.displayName = displayName;
    }

    public String getUsername() {
        return username.getUsername().toString();
    }

    public Username asUsernameObject() {
        return username;
    }

    public Set<GrantedAuthority> getAuthorities() {
        return authorities;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean isAnonymous() {
        return username.isAnonymous();
    }

    public boolean isAgent() {
        return authorities.contains(SessionAuthority.ROLE_AGENT.asAuthority());
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        return o instanceof GoUserPrincipal that &&
            Objects.equals(authorities, that.authorities) &&
            Objects.equals(displayName, that.displayName) &&
            Objects.equals(username, that.username);
    }

    @Override
    public int hashCode() {
        int result = authorities != null ? authorities.hashCode() : 0;
        result = 31 * result + (displayName != null ? displayName.hashCode() : 0);
        result = 31 * result + (username != null ? username.hashCode() : 0);
        return result;
    }
}
