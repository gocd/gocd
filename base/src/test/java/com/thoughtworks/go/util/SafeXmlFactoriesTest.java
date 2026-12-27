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
package com.thoughtworks.go.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.xml.sax.InputSource;

import javax.xml.stream.XMLStreamReader;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SafeXmlFactoriesTest {
    private static final String INTERNAL_ENTITY = "<!DOCTYPE a [<!ENTITY e 'text'>]><a>&e;</a>";

    @Test
    void documentsShouldAllowDoctypeWithoutExternalAccess(@TempDir Path tempDir) throws Exception {
        assertThat(parseDocument(INTERNAL_ENTITY)).isEqualTo("text");
        assertThatThrownBy(() -> parseDocument(externalEntity(tempDir))).hasMessageContaining("'file' access is not allowed");
    }

    @Test
    void streamsShouldNotResolveEntities(@TempDir Path tempDir) throws Exception {
        assertThat(parseStream("<!DOCTYPE a><a>text</a>")).isEqualTo("text");
        assertThatThrownBy(() -> parseStream(INTERNAL_ENTITY)).hasMessageContaining("not declared");
        assertThatThrownBy(() -> parseStream(externalEntity(tempDir))).hasMessageContaining("not declared");
    }

    @Test
    void transformersShouldAllowDoctypeWithoutExternalAccess(@TempDir Path tempDir) throws Exception {
        assertThat(transform(INTERNAL_ENTITY)).isEqualTo("<a>text</a>");
        assertThatThrownBy(() -> transform(externalEntity(tempDir))).hasMessageContaining("'file' access is not allowed");
    }

    private static String externalEntity(Path tempDir) throws Exception {
        Path file = Files.writeString(tempDir.resolve("file.txt"), "file-content");
        return "<!DOCTYPE a [<!ENTITY e SYSTEM '%s'>]><a>&e;</a>".formatted(file.toUri());
    }

    private static String parseDocument(String xml) throws Exception {
        return SafeXmlFactories.newDocumentBuilderFactory().newDocumentBuilder().parse(new InputSource(new StringReader(xml))).getDocumentElement().getTextContent();
    }

    private static String parseStream(String xml) throws Exception {
        XMLStreamReader reader = SafeXmlFactories.newXMLInputFactory().createXMLStreamReader(new StringReader(xml));
        while (!reader.isStartElement()) {
            reader.next();
        }
        return reader.getElementText();
    }

    private static String transform(String xml) throws Exception {
        Transformer transformer = SafeXmlFactories.newTransformerFactory().newTransformer();
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        StringWriter writer = new StringWriter();
        transformer.transform(new StreamSource(new StringReader(xml)), new StreamResult(writer));
        return writer.toString();
    }
}
