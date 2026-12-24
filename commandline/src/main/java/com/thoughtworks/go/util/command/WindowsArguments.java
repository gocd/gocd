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

/**
 * {@link ProcessBuilder} does not escape quotes within arguments on Windows by default, allowing them to be split.
 *
 * @see <a href="https://learn.microsoft.com/en-us/cpp/c-language/parsing-c-command-line-arguments">Parsing C command-line arguments</a>
 */
final class WindowsArguments {
    private WindowsArguments() {
    }

    static String quoteIfNecessary(String arg) {
        if (isQuotedByJdk() || (!arg.isEmpty() && arg.chars().noneMatch(WindowsArguments::needsQuoting))) {
            return arg;
        }

        StringBuilder quoted = new StringBuilder(arg.length() + 2).append('"');
        int backslashes = 0;
        for (int i = 0; i < arg.length(); i++) {
            char c = arg.charAt(i);
            if (c == '\\') {
                backslashes++;
                continue;
            }
            quoted.repeat('\\', c == '"' ? backslashes * 2 + 1 : backslashes).append(c);
            backslashes = 0;
        }
        return quoted.repeat('\\', backslashes * 2).append('"').toString();
    }

    private static boolean isQuotedByJdk() {
        return "false".equalsIgnoreCase(System.getProperty("jdk.lang.Process.allowAmbiguousCommands"));
    }

    private static boolean needsQuoting(int c) {
        return c == '"' || Character.isWhitespace(c) || Character.isSpaceChar(c);
    }
}
