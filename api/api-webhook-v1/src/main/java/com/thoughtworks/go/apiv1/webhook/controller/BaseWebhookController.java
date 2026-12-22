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

package com.thoughtworks.go.apiv1.webhook.controller;

import com.thoughtworks.go.api.ApiController;
import com.thoughtworks.go.api.ApiVersion;
import com.thoughtworks.go.apiv1.webhook.controller.validation.WebhookValidation;
import com.thoughtworks.go.spark.Routes;
import com.thoughtworks.go.spark.spring.SparkSpringController;
import spark.Response;

import static java.net.HttpURLConnection.HTTP_ACCEPTED;

public abstract class BaseWebhookController extends ApiController implements SparkSpringController, WebhookValidation {
    public static final String PING_RESPONSE = "pong";

    public static final String SUCCESS_RESPONSE = "OK!";

    public static final String NO_MATCHING_MATERIALS_RESPONSE = "No matching materials!";

    protected BaseWebhookController(ApiVersion apiVersion) {
        super(apiVersion);
    }

    @Override
    public String controllerBasePath() {
        return Routes.Webhook.BASE;
    }

    /**
     * Webhooks are authenticated by their payload signatures rather than the session, and may not send JSON.
     */
    @Override
    protected boolean useDefaultCsrfProtection() {
        return false;
    }

    protected String success(final Response response) {
        return accepted(response, SUCCESS_RESPONSE);
    }

    protected String acknowledge(final Response response) {
        return accepted(response, PING_RESPONSE);
    }

    protected String accepted(Response response, String message) {
        return renderMessage(response, HTTP_ACCEPTED, message);
    }
}
