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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.xml.sax.SAXParseException;

import static org.assertj.core.api.Assertions.assertThat;

public class XsdErrorTranslatorTest {
    private XsdErrorTranslator translator;

    @BeforeEach
    public void setUp() {
        translator = new XsdErrorTranslator();
    }

    @Test
    public void shouldOnlyRememberTheFirstValidationError() {
        translator.error(new SAXParseException("cvc-pattern-valid: Value 'abc!!!' is not facet-valid with respect to pattern '[Some-Pattern]' for type 'nameType'.", null));
        translator.error(new SAXParseException("cvc-elt.1.a: Cannot find the declaration of element 'element'", null));
        assertThat(translator.translate()).isEqualTo("Name is invalid. \"abc!!!\" should conform to the pattern - [Some-Pattern]");
    }

    @Test
    public void shouldTranslateEvenIfSomeArgumentsAreEmpty() {
        translator.error(new SAXParseException("cvc-pattern-valid: Value '' is not facet-valid with respect to pattern '[Some-Pattern]' for type 'nameType'.", null));
        assertThat(translator.translate()).isEqualTo("Name is invalid. \"\" should conform to the pattern - [Some-Pattern]");
    }

    @Test
    public void shouldHandleSingleQuotesInArguments() {
        translator.error(new SAXParseException("cvc-pattern-valid: Value 'Go's' is not facet-valid with respect to pattern '[Some-Pattern]' for type 'nameType'.", null));
        assertThat(translator.translate()).isEqualTo("Name is invalid. \"Go's\" should conform to the pattern - [Some-Pattern]");
    }

    @Test
    public void shouldRemoveErrorCodeIfNoSpecificMappingDefined() {
        translator.error(new SAXParseException("cvc-elt.1.a: Cannot find the declaration of element 'element'", null));
        assertThat(translator.translate()).isEqualTo("Cannot find the declaration of element 'element'");
    }

    @Test
    public void shouldReturnOriginalErrorIfErrorMessageDoesNotContainCVCPattern() {
        translator.error(new SAXParseException("Duplicate unique value [coverage] declared for identity constraint of element \"properties\".", null));
        assertThat(translator.translate()).isEqualTo("Duplicate unique value [coverage] declared for identity constraint of element \"properties\".");
    }

    @Test
    public void shouldReturnOriginalErrorIfErrorMessageContainsIncompleteCVCPattern() {
        translator.error(new SAXParseException("cvc : starts with cvc and has colon", null));
        assertThat(translator.translate()).isEqualTo("cvc : starts with cvc and has colon");
    }

    @Test
    public void shouldHumanizeTheNameTypeInTheErrorMessage() {
        translator.error(new SAXParseException("cvc-pattern-valid: Value 'abc!!' is not facet-valid with respect to pattern '[Some-Pattern]' for type 'environmentName'.", null));
        assertThat(translator.translate()).isEqualTo("Environment name is invalid. \"abc!!\" should conform to the pattern - [Some-Pattern]");
    }

    @Test
    public void shouldRemoveTypeInTheErrorMessage() {
        translator.error(new SAXParseException("cvc-pattern-valid: Value 'abc!!' is not facet-valid with respect to pattern '[Some-Pattern]' for type 'environmentNameType'.", null));
        assertThat(translator.translate()).isEqualTo("Environment name is invalid. \"abc!!\" should conform to the pattern - [Some-Pattern]");
    }

    @Test
    public void shouldHumanizeAndCapitalizeRequiredAttributeErrors() {
        translator.error(new SAXParseException("cvc-complex-type.4: Attribute 'searchBase' must appear on element 'Ldap'.", null));
        assertThat(translator.translate()).isEqualTo("\"Search base\" is required for Ldap");
    }
}
