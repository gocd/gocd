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
package com.microsoft.tfs.util.xml;

import com.thoughtworks.go.util.SafeXmlFactories;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerConfigurationException;
import javax.xml.transform.TransformerFactory;

/**
 * Replaces the TFS SDK class removed by trimTfsSdkJar (see build.gradle) with one which does not access external DTDs or entities.
 */
@SuppressWarnings("unused") // Tested indirectly via TfsSDKXmlParsingTest
public class JAXPUtils {
    public static DocumentBuilderFactory newDocumentBuilderFactory() {
        DocumentBuilderFactory factory = SafeXmlFactories.newDocumentBuilderFactory();
        factory.setNamespaceAware(true);
        return factory;
    }

    public static DocumentBuilder newDocumentBuilder(DocumentBuilderFactory factory) {
        try {
            return factory.newDocumentBuilder();
        } catch (ParserConfigurationException e) {
            throw new XMLException(e);
        }
    }

    public static TransformerFactory newTransformerFactory() {
        return SafeXmlFactories.newTransformerFactory();
    }

    public static Transformer newTransformer(TransformerFactory factory) {
        try {
            return factory.newTransformer();
        } catch (TransformerConfigurationException e) {
            throw new XMLException(e);
        }
    }
}
