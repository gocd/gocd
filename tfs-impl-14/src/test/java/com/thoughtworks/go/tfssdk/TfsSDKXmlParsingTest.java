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
package com.thoughtworks.go.tfssdk;

import com.microsoft.tfs.core.ws.runtime.stax.StaxFactoryProvider;
import com.microsoft.tfs.util.xml.DOMCreateUtils;
import com.microsoft.tfs.util.xml.DOMSerializeUtils;
import com.microsoft.tfs.util.xml.XMLException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.Element;

import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

public class TfsSDKXmlParsingTest {
    private String xmlWithExternalEntity;

    @BeforeEach
    public void setUp(@TempDir Path tempDir) throws Exception {
        Path file = Files.writeString(tempDir.resolve("file.txt"), "file-content");
        xmlWithExternalEntity = "<!DOCTYPE a [<!ENTITY e SYSTEM '%s'>]><a>&e;</a>".formatted(file.toUri());
    }

    @Test
    public void shouldParseDocuments() {
        Element element = DOMCreateUtils.parseString("<n:a xmlns:n='urn:n'>text</n:a>").getDocumentElement();

        assertThat(element.getNamespaceURI()).isEqualTo("urn:n");
        assertThat(element.getTextContent()).isEqualTo("text");
    }

    @Test
    public void shouldSerializeDocuments() {
        assertThat(DOMSerializeUtils.toString(DOMCreateUtils.parseString("<a>text</a>"), DOMSerializeUtils.NONE)).isEqualTo("<a>text</a>");
    }

    @Test
    public void shouldNotResolveExternalEntitiesWithinDocuments() {
        assertThatThrownBy(() -> DOMCreateUtils.parseString(xmlWithExternalEntity))
            .isInstanceOf(XMLException.class)
            .hasMessageContaining("'file' access is not allowed");
    }

    @Test
    public void shouldNotResolveEntitiesWithinStreams() {
        assertThatThrownBy(() -> readElementText(xmlWithExternalEntity))
            .isInstanceOf(XMLStreamException.class)
            .hasMessageContaining("entity \"e\" was referenced, but not declared");
    }

    private static String readElementText(String xml) throws XMLStreamException {
        XMLStreamReader reader = StaxFactoryProvider.getXMLInputFactory(true).createXMLStreamReader(new StringReader(xml));
        while (!reader.isStartElement()) {
            reader.next();
        }
        return reader.getElementText();
    }
}
