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
package com.thoughtworks.go.util.command;

import com.thoughtworks.go.util.NamedProcessTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import uk.org.webcompere.systemstubs.properties.SystemProperties;

import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

class WindowsArgumentsTest {

    @ParameterizedTest
    @ValueSource(strings = {"plain", "--option=value", "C:\\dir\\file", "C:\\dir\\", "\\\\server\\share", "'single'", "a&b", "%VAR%"})
    void shouldNotQuoteUnnecessarily(String arg) {
        assertThat(WindowsArguments.quoteIfNecessary(arg)).isEqualTo(arg);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
        "``            | \"\"",
        "a b           | \"a b\"",
        "`a\tb`        | \"a\tb\"",
        "C:\\a b\\c    | \"C:\\a b\\c\"",
        "C:\\a b\\     | \"C:\\a b\\\\\"",
        "a\"b          | \"a\\\"b\"",
        "a\\\"b        | \"a\\\\\\\"b\"",
        "a\\\\\"b      | \"a\\\\\\\\\\\"b\"",
        "\"            | \"\\\"\"",
        "\"quoted\"    | \"\\\"quoted\\\"\"",
        "a\" \"--b     | \"a\\\" \\\"--b\"",
    })
    void shouldQuoteAndEscape(String arg, String expected) {
        assertThat(WindowsArguments.quoteIfNecessary(arg)).isEqualTo(expected);
    }

    @Test
    void shouldNotQuoteWhenJdkDoesSo() throws Exception {
        new SystemProperties("jdk.lang.Process.allowAmbiguousCommands", "false").execute(() ->
            assertThat(WindowsArguments.quoteIfNecessary("a \"b\"")).isEqualTo("a \"b\""));
    }

    @Test
    void shouldPassArgumentsToProcessesUnchanged() {
        List<String> args = List.of("plain", "a b", "", "a\"b", "\"", "\"quoted\"", "a\" \"--b", "a\\", "a b\\", "a\\\"b", "a&b", "a^b", "%PATH%", "a|b", "<a>", "it's", "a\tb");
        assertThat(argsReceivedFor(args)).isEqualTo(args);
    }

    @Test
    void shouldPassArbitraryCombinationsToProcessesUnchanged() {
        Random random = new Random(42);
        String special = "\"\"\"\\\\\\  \t'&|<>^%!()ab-=/";
        for (int batch = 0; batch < 5; batch++) {
            List<String> args = IntStream.range(0, 500)
                .mapToObj(i -> random.ints(random.nextInt(12), 0, special.length())
                    .mapToObj(c -> String.valueOf(special.charAt(c)))
                    .collect(Collectors.joining()))
                .toList();
            assertThat(argsReceivedFor(args)).isEqualTo(args);
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void shouldAllowQuotingToBeDisabledForShells() {
        String output = CommandLine.createCommandLine("cmd").withoutWindowsArgumentQuoting().withEncoding(UTF_8)
            .withArgs("/s", "/c", "\"", "echo", "\"a b\"", "\"")
            .runOrBomb(new NamedProcessTag("test")).outputAsString();
        assertThat(output.trim()).isEqualTo("\"a b\"");
    }

    private static List<String> argsReceivedFor(List<String> args) {
        return CommandLine.createCommandLine("java")
            .withEncoding(UTF_8)
            .withArg("../commandline/src/test/java/Echo.java")
            .withArgs(args)
            .runOrBomb(new NamedProcessTag("test")).output();
    }
}
