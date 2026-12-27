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

import org.xml.sax.SAXParseException;
import org.xml.sax.helpers.DefaultHandler;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.apache.commons.lang3.StringUtils.capitalize;
import static org.apache.commons.lang3.StringUtils.splitByCharacterTypeCamelCase;

public class XsdErrorTranslator extends DefaultHandler {
    private boolean validationError = false;
    private SAXParseException saxParseException = null;

    private static final List<ErrorMapping> ERROR_MAPPINGS = List.of(
        new ErrorMapping(
            "cvc-complex-type.4: Attribute '(.*)' must appear on element '(.*)'.",
            m -> "\"%s\" is required for %s".formatted(capitalize(humanize(m.group(1))), capitalize(m.group(2)))),

        new ErrorMapping(
            "cvc-pattern-valid: Value '(.*)' is not facet-valid with respect to pattern '.*' for type '#AnonType_siteUrlsiteUrlsType'.",
            m -> "siteUrl \"%s\" is invalid. It must start with ‘http://’ or ‘https://’".formatted(m.group(1))),

        new ErrorMapping(
            "cvc-pattern-valid: Value '(.*)' is not facet-valid with respect to pattern '.*' for type '#AnonType_secureSiteUrlsiteUrlsType'.",
            m -> "secureSiteUrl \"%s\" is invalid. It must be a secure URL (should start with ‘https://’)".formatted(m.group(1))),

        new ErrorMapping(
            "cvc-pattern-valid: Value '(.*)' is not facet-valid with respect to pattern '(.*)' for type '(.*)'.",
            m -> "%s is invalid. \"%s\" should conform to the pattern - %s".formatted(capitalize(humanize(m.group(3)).replace(" type", "")), m.group(1), m.group(2))),

        new ErrorMapping(
            "cvc-[^:]+: (.*)",
            m -> m.group(1))
    );

    public static String humanize(String s) {
        return String.join(" ", splitByCharacterTypeCamelCase(s)).toLowerCase();
    }

    private record ErrorMapping(Pattern pattern, Function<MatchResult, String> translation) {
        private ErrorMapping(String pattern, Function<MatchResult, String> translation) {
            this(Pattern.compile(pattern), translation);
        }

        public Optional<String> translate(String message) {
            Matcher matcher = pattern.matcher(message);
            return matcher.matches() ? Optional.of(translation.apply(matcher)) : Optional.empty();
        }
    }

    @Override
    public void error(SAXParseException exception) {
        if (!validationError) {
            validationError = true;
            saxParseException = exception;
        }
    }

    @Override
    public void fatalError(SAXParseException exception) {
        if (!validationError) {
            validationError = true;
            saxParseException = exception;
        }
    }

    @Override
    public void warning(SAXParseException exception) {

    }

    public String translate() {
        String msg = saxParseException.getMessage();
        return ERROR_MAPPINGS.stream()
            .flatMap(errorMapping -> errorMapping.translate(msg).stream())
            .findFirst()
            .orElse(msg);
    }

    public boolean hasValidationError() {
        return validationError;
    }
}
