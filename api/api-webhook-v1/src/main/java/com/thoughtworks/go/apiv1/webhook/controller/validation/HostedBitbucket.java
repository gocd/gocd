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

package com.thoughtworks.go.apiv1.webhook.controller.validation;

import com.thoughtworks.go.apiv1.webhook.request.WebhookRequest;
import com.thoughtworks.go.config.exceptions.HttpException;
import com.thoughtworks.go.util.DigestUtils;
import com.thoughtworks.go.util.SystemUtil;

import java.util.HexFormat;
import java.util.Set;
import java.util.function.Function;

import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.Objects.requireNonNullElse;
import static org.apache.commons.lang3.StringUtils.isBlank;

public class HostedBitbucket implements ValidateAuth.Provider {
    public static final Set<String> PUSH = Set.of("repo:refs_changed");
    public static final Set<String> PR = Set.of("pr:opened", "pr:merged", "pr:declined", "pr:delete");
    public static final Set<String> PING = Set.of("diagnostics:ping");

    public static String calculateSignature(String secret, String content) {
        return "sha256=" + HexFormat.of().formatHex(DigestUtils.hmacSha256(secret.getBytes(UTF_8)).doFinal(requireNonNullElse(content, "").getBytes(UTF_8)));
    }

    @Override
    public void auth(final String webhookSecret, final WebhookRequest request, final Function<String, HttpException> fail) {
        if (PING.contains(request.event())) {
            return;
        }

        final String signature = request.authToken();

        if (isBlank(signature)) {
            throw fail.apply("No HMAC signature specified via 'X-Hub-Signature' header!");
        }

        final String expectedSignature = calculateSignature(webhookSecret, request.contents());

        if (!SystemUtil.equalsSecure(expectedSignature, signature)) {
            throw fail.apply("HMAC signature specified via 'X-Hub-Signature' did not match!");
        }
    }

    public HostedBitbucket() {
    }
}
