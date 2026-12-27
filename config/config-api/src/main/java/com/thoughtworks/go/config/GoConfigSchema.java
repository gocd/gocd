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
package com.thoughtworks.go.config;

import com.thoughtworks.go.util.FunctionalUtils;
import org.xml.sax.SAXException;

import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import java.net.URL;
import java.util.function.Supplier;

import static com.thoughtworks.go.util.ExceptionUtils.bomb;

public class GoConfigSchema {

    public static final int VERSION = 139;

    private static final Supplier<Schema> CURRENT_SCHEMA = FunctionalUtils.memoize(() -> loadSchema(VERSION));

    public static Schema getCurrentSchema() {
        return CURRENT_SCHEMA.get();
    }

    public static Schema getSchema(int version) {
        return version == VERSION ? getCurrentSchema() : loadSchema(version);
    }

    private static Schema loadSchema(int version) {
        String schema = resolveSchemaFile(version);
        URL resource = GoConfigSchema.class.getResource(schema);
        if (resource == null) {
            throw bomb("Unable to find resource for " + schema);
        }
        try {
            SchemaFactory factory = SchemaFactory.newDefaultInstance();
            // Some historical schemas do not pass full checking
            factory.setFeature("http://apache.org/xml/features/validation/schema-full-checking", false);
            return factory.newSchema(resource);
        } catch (SAXException e) {
            throw bomb("Unable to load schema " + schema, e);
        }
    }

    static String resolveSchemaFile(int version) {
        if (version == VERSION) {
            return "/cruise-config.xsd";
        } else {
            return "/schemas/" + version + "_cruise-config.xsd";
        }
    }
}
