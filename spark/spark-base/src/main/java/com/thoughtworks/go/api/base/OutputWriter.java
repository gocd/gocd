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
package com.thoughtworks.go.api.base;

import com.fasterxml.jackson.databind.JsonNode;
import com.thoughtworks.go.config.CaseInsensitiveString;
import org.jetbrains.annotations.Nullable;

import java.io.Closeable;
import java.util.Collection;
import java.util.Date;
import java.util.function.Consumer;

@SuppressWarnings("UnusedReturnValue")
public interface OutputWriter extends Closeable {
    OutputWriter add(String key, String value);

    OutputWriter add(String key, Enum<?> value);

    OutputWriter add(String key, Double value);

    OutputWriter add(String key, CaseInsensitiveString value);

    OutputWriter addIfNotNull(String key, String value);

    OutputWriter addIfNotBlank(String key, String value);

    OutputWriter addIfNotNull(String key, CaseInsensitiveString value);

    OutputWriter addIfNotNull(String key, Long value);

    OutputWriter addIfNotNull(String key, Integer value);

    OutputWriter addWithDefaultIfBlank(String key, String value, @Nullable String defaultValue);

    OutputWriter add(String key, int value);

    OutputWriter add(String key, boolean value);

    OutputWriter add(String key, long value);

    OutputWriter add(String key, Date value);

    OutputWriter addIfNotNull(String key, Date value);

    OutputWriter addInMillis(String key, Date value);

    OutputWriter addInMillisIfNotNull(String key, Date value);

    OutputWriter addChild(String key, Consumer<OutputWriter> representer);

    OutputWriter addChildList(String key, Consumer<OutputListWriter> representer);

    OutputWriter addChildList(String key, Collection<String> values);

    OutputWriter addLinks(Consumer<OutputLinkWriter> representer);

    OutputWriter addEmbedded(Consumer<OutputWriter> representer);

    OutputWriter add(String key, JsonNode jsonNode);

    void renderNull(String key);

    OutputWriter addIfNotNull(String key, Double value);

    /**
     * Adds a value encrypted with the server's key, unless they are being hidden from the current user.
     */
    OutputWriter addEncrypted(String key, String encryptedValue);

    /**
     * @see #addEncrypted(String, String)
     */
    OutputWriter addEncryptedIfNotNull(String key, String encryptedValue);
}
