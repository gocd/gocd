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

import org.apache.commons.lang3.StringUtils;

import java.io.Serializable;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.apache.commons.lang3.Strings.CI;

@ConfigAttributeValue(fieldName = "name", createForNull = false)
public class CaseInsensitiveString implements Comparable<CaseInsensitiveString>, Serializable {
    private static final Comparator<CaseInsensitiveString> COMPARATOR = Comparator
        .comparing(CaseInsensitiveString::toString, CI::compare)
        .thenComparingInt(CaseInsensitiveString::hashCode);

    private final String name;
    private final int hashCode;

    public CaseInsensitiveString(String name) {
        this.name = name;
        this.hashCode = Objects.hashCode(toCanonicalRepresentation());
    }

    @Override
    public String toString() {
        return name;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        CaseInsensitiveString that = (CaseInsensitiveString) o;
        return hashCode == that.hashCode && CI.equals(name, that.name);
    }

    @Override
    public int hashCode() {
        return hashCode;
    }

    public boolean isEmpty() {
        return StringUtils.isEmpty(name);
    }

    @Override
    protected Object clone() {
        return cis(name);
    }

    @Override
    public int compareTo(CaseInsensitiveString other) {
        return COMPARATOR.compare(this, other);
    }

    public String toLower() {
        return toCanonicalRepresentation();
    }

    private String toCanonicalRepresentation() {
        return name == null ? null : name.toLowerCase(Locale.ROOT);
    }

    public String toUpper() {
        return name == null ? null : name.toUpperCase(Locale.ROOT);
    }

    public static CaseInsensitiveString cis(String string) {
        return new CaseInsensitiveString(string);
    }

    public static String str(CaseInsensitiveString str) {
        return str == null ? null : str.toString();
    }

    public static boolean isEmpty(CaseInsensitiveString string) {
        return string == null || string.isEmpty();
    }

    public static List<CaseInsensitiveString> list(List<String> strings) {
        return toList(strings.stream());
    }

    public static List<CaseInsensitiveString> list(String... strings) {
        return toList(Arrays.stream(strings));
    }

    public static List<String> toStringList(Collection<CaseInsensitiveString> strings) {
        return toStringList(strings.stream());
    }

    public static List<String> toStringList(CaseInsensitiveString... strings) {
        return toStringList(Arrays.stream(strings));
    }

    private static List<CaseInsensitiveString> toList(Stream<String> stream) {
        return stream.map(CaseInsensitiveString::new).collect(Collectors.toList());
    }

    private static List<String> toStringList(Stream<CaseInsensitiveString> stream) {
        return stream.map(CaseInsensitiveString::toString).collect(Collectors.toList());
    }
}
