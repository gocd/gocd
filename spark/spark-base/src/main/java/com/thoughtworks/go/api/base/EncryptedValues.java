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

import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Predicate;

import static java.util.stream.Collectors.toCollection;

/**
 * Whether to include values encrypted with the server's key within some output.
 */
public class EncryptedValues {
    public static final EncryptedValues INCLUDED = includedIf(true);
    public static final EncryptedValues OMITTED = includedIf(false);

    /**
     * Fails when adding any encrypted value, so that including them is always a deliberate choice.
     */
    public static final EncryptedValues UNSPECIFIED = new EncryptedValues(false, Set.of()) {
        @Override
        boolean included() {
            throw new IllegalStateException("Specify whether to include encrypted values using " + EncryptedValues.class.getSimpleName() + " before adding them to output.");
        }
    };

    private final boolean included;
    private final Set<?> includedItems;

    private EncryptedValues(boolean included, Set<?> includedItems) {
        this.included = included;
        this.includedItems = includedItems;
    }

    boolean included() {
        return included;
    }

    public boolean includedFor(Object item) {
        return included() || includedItems.contains(item);
    }

    public static EncryptedValues includedIf(boolean included) {
        return new EncryptedValues(included, Set.of());
    }

    /**
     * Applies to items added via {@link OutputListWriter#addChild(Object, BiConsumer)}. These need to be the same instances,
     * as config entities are mutable and compared by their content.
     */
    public static <T> EncryptedValues includedIf(Predicate<T> isIncluded, Collection<T> items) {
        return new EncryptedValues(false, items.stream()
            .filter(isIncluded)
            .collect(toCollection(() -> Collections.newSetFromMap(new IdentityHashMap<>()))));
    }
}
