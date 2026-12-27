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
package com.microsoft.tfs.core.ws.runtime.stax;

import com.thoughtworks.go.util.SafeXmlFactories;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLOutputFactory;

/**
 * Replaces the TFS SDK class removed by trimTfsSdkJar (see build.gradle) with one which does not support DTDs.
 */
@SuppressWarnings("unused") // Tested indirectly via TfsSDKXmlParsingTest
public abstract class StaxFactoryProvider {
    public static XMLInputFactory getXMLInputFactory(boolean setCoalescing) {
        XMLInputFactory factory = SafeXmlFactories.newXMLInputFactory();
        if (setCoalescing) {
            factory.setProperty(XMLInputFactory.IS_COALESCING, true);
            factory.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, true);
        }
        return factory;
    }

    public static XMLOutputFactory getXMLOutputFactory() {
        return XMLOutputFactory.newInstance();
    }
}
