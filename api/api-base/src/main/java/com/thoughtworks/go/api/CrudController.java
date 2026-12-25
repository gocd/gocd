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

import com.thoughtworks.go.api.base.EncryptedValues;
import com.thoughtworks.go.api.base.OutputWriter;
import com.thoughtworks.go.api.util.MessageJson;
import com.thoughtworks.go.config.exceptions.EntityType;
import com.thoughtworks.go.config.exceptions.RecordNotFoundException;
import com.thoughtworks.go.server.service.result.HttpLocalizedOperationResult;
import spark.Request;
import spark.Response;

import java.util.function.Consumer;

public interface CrudController<Entity> extends ControllerMethods {
    String etagFor(Entity entityFromServer);

    default String etagFor(Entity entity, EncryptedValues encryptedValues) {
        String etag = etagFor(entity);
        return encryptedValues.includedFor(entity) ? etag : varyEtag(etag, "view-only");
    }

    default boolean isGetOrHeadRequestFresh(Request req, Entity entity) {
        return fresh(req, etagFor(entity));
    }

    default boolean isPutRequestStale(Request req, Entity entity) {
        String etagFromClient = getIfMatch(req);
        if (etagFromClient == null) {
            return true;
        }
        String etagFromServer = etagFor(entity);
        return !etagFromClient.equals(etagFromServer);
    }

    default void setEtagHeaderFor(Response res, Entity entity) {
        setEtagHeader(res, etagFor(entity));
    }

    default Entity fetchEntityFromConfig(String nameOrId) {
        Entity entity = doFetchEntityFromConfig(nameOrId);
        if (entity == null) {
            throw new RecordNotFoundException(getEntityType(), nameOrId);
        }
        return entity;
    }

    default Entity fetchEntityFromConfig() {
        Entity entity = doFetchEntityFromConfig();
        if (entity == null) {
            throw new RecordNotFoundException(getEntityType());
        }
        return entity;
    }

    default Entity doFetchEntityFromConfig() {
        throw new UnsupportedOperationException("Subclasses must implement");
    }

    EntityType getEntityType();

    default Entity doFetchEntityFromConfig(String name) {
        throw new UnsupportedOperationException("Subclasses must implement");
    }

    Entity buildEntityFromRequestBody(Request req);

    default String handleCreateOrUpdateResponse(Request req, Response res, Entity entity, HttpLocalizedOperationResult result) {
        if (result.isSuccessful()) {
            setEtagHeaderFor(res, entity);
            return jsonize(req, entity);
        } else {
            res.status(result.httpCode());

            String errorMessage = result.message();

            return null == entity ? MessageJson.create(errorMessage) : MessageJson.create(errorMessage, jsonWriter(entity));
        }
    }

    default String handleSimpleMessageResponse(Response res, HttpLocalizedOperationResult result) {
        if (!result.isSuccessful()) {
            res.status(result.httpCode());
        }

        return MessageJson.create(result.message());
    }

    /**
     * Override if only some users who can access the controller can edit the entity.
     */
    default EncryptedValues encryptedValuesHandling(Entity entity) {
        return encryptedValuesHandling();
    }

    default String jsonize(Request req, Entity entity) {
        return jsonizeAsTopLevelObject(req, encryptedValuesHandling(entity), jsonWriter(entity));
    }

    Consumer<OutputWriter> jsonWriter(Entity entity);
}
