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
package com.thoughtworks.go.util.command;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Optional;

import static org.apache.commons.lang3.StringUtils.*;

public class UrlUserInfo {
    static final String MASKED_VALUE = "******";

    private String username;
    private String password;

    //To handle - BUG #5471
    private boolean possiblyToken;

    public UrlUserInfo(String colonSeparatedCredentials) {
        if (colonSeparatedCredentials != null) {
            final String[] parts = colonSeparatedCredentials.split(":", 2);
            this.username = parts[0];
            this.password = parts.length == 2 ? parts[1] : null;
            this.possiblyToken = parts.length == 1;
        }
    }

    public UrlUserInfo(String username, String password) {
        this.username = username;
        this.password = password;
    }

    public static boolean hasUserInfo(String url) {
        if (urlCannotHaveUserInfo(url)) {
            return false;
        }

        try {
            return isNotBlank(new URI(url).getUserInfo());
        } catch (URISyntaxException ignore) {
            return false;
        }
    }

    static boolean urlCannotHaveUserInfo(String url) {
        return url == null || !url.contains("@");
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    public boolean isPossiblyToken() {
        return possiblyToken;
    }

    public String maskedUserInfo() {
        if (this.username == null && this.password == null) {
            return null;
        }

        final StringBuilder builder = new StringBuilder();
        if (this.username != null) {
            builder.append(possiblyToken ? MASKED_VALUE : this.username);
        }

        if (this.password != null) {
            builder.append(":").append(MASKED_VALUE);
        }
        return builder.toString();
    }

    public String asString() {
        if (this.username == null && this.password == null) {
            return null;
        }

        final StringBuilder builder = new StringBuilder();
        if (this.username != null) {
            builder.append(this.username);
        }

        if (this.password != null) {
            builder.append(":").append(this.password);
        }
        return builder.toString();
    }

    /**
     * The user info exactly as written in a URL, i.e. still encoded, without requiring it to be a valid URI. Tools
     * such as Git accept URLs with e.g. an unencoded "@" or "|" in a password, so everything before the last "@" in the
     * authority is treated as user info.
     */
    record RawUserInfo(String scheme, String userInfo, String afterUserInfo) {
        static Optional<RawUserInfo> from(String url) {
            if (urlCannotHaveUserInfo(url)) {
                return Optional.empty();
            }
            String afterScheme = substringAfter(url, "://");
            int authorityEnd = indexOfAny(afterScheme, "/?#");
            int userInfoEnd = afterScheme.lastIndexOf('@', (authorityEnd == -1 ? afterScheme.length() : authorityEnd) - 1);
            return userInfoEnd <= 0
                ? Optional.empty()
                : Optional.of(new RawUserInfo(
                    substringBefore(url, "://"),
                    afterScheme.substring(0, userInfoEnd),
                    afterScheme.substring(userInfoEnd + 1)
            ));
        }

        String replacedWith(String userInfo) {
            return scheme + "://" + userInfo + "@" + afterUserInfo;
        }
    }
}