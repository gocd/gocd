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

import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.JDOMException;
import org.jdom2.input.SAXBuilder;
import org.jdom2.input.sax.XMLReaderSchemaFactory;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;
import org.xml.sax.InputSource;

import javax.xml.validation.Schema;
import java.io.*;
import java.util.regex.Pattern;

public class XmlUtils {
    public static void writeXml(Document document, OutputStream outputStream) throws IOException {
        xmlOutputter().output(document, outputStream);
    }

    private static XMLOutputter xmlOutputter() {
        Format format = Format.getPrettyFormat().setEncoding("utf-8").setLineSeparator("\n");
        return new XMLOutputter(format);
    }

    public static void writeXml(Element element, OutputStream outputStream) throws IOException {
        xmlOutputter().output(element, outputStream);
    }

    public static Document buildXmlDocument(InputStream inputStream) throws IOException, JDOMException {
        return safeSaxBuilder().build(inputStream);
    }

    public static Document buildXmlDocument(String xmlContent) throws JDOMException {
        try {
            return safeSaxBuilder().build(new StringReader(xmlContent));
        } catch (IOException e) {
            throw new UncheckedIOException(e); // Unlikely to happen due to use of StringReader
        }
    }

    public static Document buildValidatedXmlDocument(InputStream inputStream, Schema schema) throws IOException, JDOMException {
        return buildValidatedXmlDocument(new InputSource(inputStream), schema);
    }

    public static Document buildValidatedXmlDocument(String xmlContent, Schema schema) throws JDOMException {
        try {
            return buildValidatedXmlDocument(new InputSource(new StringReader(xmlContent)), schema);
        } catch (IOException e) {
            throw new UncheckedIOException(e); // Unlikely to happen due to use of StringReader
        }
    }

    private static Document buildValidatedXmlDocument(InputSource source, Schema schema) throws IOException, JDOMException {
        SAXBuilder builder = safeSaxBuilder();
        builder.setXMLReaderFactory(new XMLReaderSchemaFactory(schema));
        XsdErrorTranslator errorHandler = new XsdErrorTranslator();
        builder.setErrorHandler(errorHandler);

        Document document = builder.build(source);
        if (errorHandler.hasValidationError()) {
            throw new XsdValidationException(errorHandler.translate());
        }
        return document;
    }

    private static SAXBuilder safeSaxBuilder() {
        SAXBuilder builder = new SAXBuilder();
        // Disable DTDs entirely, as we don't use/rely on them - rather than just disallowing external entities
        builder.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return builder;
    }

    public static boolean doesNotMatchUsingXsdRegex(Pattern pattern, String textToMatch) {
        return !matchUsingRegex(pattern, textToMatch);
    }

    public static boolean matchUsingRegex(Pattern pattern, String textToMatch) {
        return pattern.matcher(textToMatch).matches();
    }
}
