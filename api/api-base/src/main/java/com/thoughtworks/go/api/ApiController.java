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
package com.thoughtworks.go.api;

import com.google.gson.reflect.TypeToken;
import com.thoughtworks.go.api.util.GsonTransformer;
import com.thoughtworks.go.api.util.MessageJson;
import com.thoughtworks.go.config.exceptions.BadRequestException;
import com.thoughtworks.go.server.util.RequestUtils;
import com.thoughtworks.go.spark.SparkController;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.util.InvalidMimeTypeException;
import org.springframework.util.MimeType;
import spark.Filter;
import spark.Request;
import spark.Response;
import spark.route.HttpMethod;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Map;

import static com.thoughtworks.go.api.util.HaltApiResponses.haltBecauseConfirmHeaderMissing;
import static com.thoughtworks.go.api.util.HaltApiResponses.haltBecauseJsonContentTypeExpected;
import static com.thoughtworks.go.remote.StandardHeaders.REQUEST_CONFIRM_MODIFICATION;
import static spark.Spark.before;
import static spark.Spark.path;

public abstract class ApiController implements ControllerMethods, SparkController {
    /**
     * A filter registered in the same way by all controllers, so can be replaced by that of another controller sharing the same path
     */
    public interface CommonFilter extends Filter {}

    protected static final String DEFAULT_PAGE_SIZE = "10";
    protected String BAD_PAGE_SIZE_MSG = "The query parameter 'page_size', if specified must be a number between 10 and 100.";
    protected String BAD_CURSOR_MSG = "The query parameter '%s', if specified, must be a positive integer.";
    private static final EnumSet<HttpMethod> UPDATE_HTTP_METHODS = EnumSet.of(HttpMethod.put, HttpMethod.post, HttpMethod.patch);

    /**
     * all controllers are singletons, so instance loggers are ok
     */
    protected final Logger log = LoggerFactory.getLogger(getClass());

    protected final ApiVersion apiVersion;
    protected String mimeType;

    protected ApiController(ApiVersion apiVersion) {
        this.apiVersion = apiVersion;
        this.mimeType = apiVersion.mimeType();
    }

    protected void setContentType(Request req, Response res) {
        setDefaultContentType(req, res);
    }

    private void setDefaultContentType(@SuppressWarnings("unused") Request req, Response res) {
        res.raw().setCharacterEncoding("utf-8");
        res.type(mimeType);
    }

    protected String messageJson(String message) {
        return MessageJson.create(message);
    }

    protected String renderMessage(Response res, int statusCode, String message) {
        res.status(statusCode);
        res.body(messageJson(message));
        return NOTHING;
    }

    @Override
    public void setupCommonFilters() {
        path(controllerBasePath(), () -> {
            CommonFilter setContentType = this::setDefaultContentType;
            before("", mimeType, setContentType);
            before("/*", mimeType, setContentType);

            if (useDefaultCsrfProtection()) {
                CommonFilter verifyContentType = this::verifyContentType;
                before("", mimeType, verifyContentType);
                before("/*", mimeType, verifyContentType);
            }
        });
    }

    /**
     * Whether modification requests must have a JSON body or the confirmation header, neither of which browsers can send
     * cross-origin without a CORS preflight. Controllers which opt out must protect themselves some other way, e.g. by
     * not authenticating via the session cookie.
     */
    protected boolean useDefaultCsrfProtection() {
        return true;
    }

    void verifyContentType(Request request, @SuppressWarnings("unused") Response response) throws IOException {
        if (!UPDATE_HTTP_METHODS.contains(HttpMethod.get(request.requestMethod().toLowerCase()))) {
            return;
        }

        boolean requestHasBody = request.contentLength() >= 1 || request.raw().getInputStream().available() >= 1 || "chunked".equalsIgnoreCase(request.headers("Transfer-Encoding"));

        boolean hasConfirmHeader = request.headers().stream().anyMatch(headerName -> headerName.equalsIgnoreCase(REQUEST_CONFIRM_MODIFICATION));

        if (requestHasBody) {
            if (!isJsonContentType(request) && !hasConfirmHeader) {
                throw haltBecauseJsonContentTypeExpected();
            }
        } else if (!hasConfirmHeader) {
            throw haltBecauseConfirmHeaderMissing();
        }
    }

    protected void setMultipartUpload(Request req, @SuppressWarnings("unused") Response res) {
        RequestUtils.configureMultipart(req.raw());
    }

    protected boolean isJsonContentType(Request request) {
        String mime = request.headers("Content-Type");
        if (mime == null || mime.isBlank()) {
            return false;
        }
        try {
            MimeType mimeType = MimeType.valueOf(mime);
            return "application".equals(mimeType.getType()) && "json".equals(mimeType.getSubtype());
        } catch (InvalidMimeTypeException e) {
            return false;
        }
    }

    @Override
    public String getMimeType() {
        return mimeType;
    }

    protected Map<String, Object> readRequestBodyAsJSON(Request req) {
        Map<String, Object> map = GsonTransformer.getInstance().fromJson(req.body(), new TypeToken<Map<String, Object>>() {}.getType());
        if (map == null) {
            return Collections.emptyMap();
        }
        return map;
    }

    protected static Filter onlyOn(Filter filter, HttpMethod... allowedMethods) {
        return (request, response) -> {
            if (Arrays.stream(allowedMethods).anyMatch(m -> m.name().equalsIgnoreCase(request.requestMethod()))) {
                filter.handle(request, response);
            }
        };
    }

    protected int getPageSize(Request request) {
        int offset;
        try {
            offset = Integer.parseInt(request.queryParamOrDefault("page_size", DEFAULT_PAGE_SIZE));
            if (offset < 10 || offset > 100) {
                throw new BadRequestException(BAD_PAGE_SIZE_MSG);
            }
        } catch (NumberFormatException e) {
            throw new BadRequestException(BAD_PAGE_SIZE_MSG);
        }
        return offset;
    }

    protected long beforeCursor(Request request) {
        return getCursor(request, "before");
    }

    protected long afterCursor(Request request) {
        return getCursor(request, "after");
    }

    protected long getCursor(Request request, String key) {
        long cursor = 0;
        try {
            String value = request.queryParams(key);
            if (value == null || value.isBlank()) {
                return cursor;
            }
            cursor = Long.parseLong(value);
        } catch (NumberFormatException nfe) {
            throw new BadRequestException(String.format(BAD_CURSOR_MSG, key));
        }
        return cursor;
    }
}
