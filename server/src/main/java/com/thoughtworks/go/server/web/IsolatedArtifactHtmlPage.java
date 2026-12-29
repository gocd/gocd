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
package com.thoughtworks.go.server.web;

import javax.servlet.http.HttpServletResponse;
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static java.nio.charset.StandardCharsets.ISO_8859_1;

/**
 * Adds a script to the start of the head of HTML artifacts, so that they work better when isolated. If there is no head,
 * browsers create one for a script at the start of the html element. Pages with neither are sent unchanged.
 */
class IsolatedArtifactHtmlPage {
    static final String SCRIPT = "artifacts/isolated_html_artifact_shim.js";

    private static final Pattern HEAD = Pattern.compile("<head(\\s[^>]*)?>", Pattern.CASE_INSENSITIVE);
    private static final Pattern HTML = Pattern.compile("<html(\\s[^>]*)?>", Pattern.CASE_INSENSITIVE);
    private static final int MAX_SCRIPT_POSITION = 8192;

    private IsolatedArtifactHtmlPage() {
    }

    static void send(File page, String scriptUrl, HttpServletResponse response) throws IOException {
        try (BufferedInputStream input = new BufferedInputStream(new FileInputStream(page))) {
            input.mark(MAX_SCRIPT_POSITION);
            // Only used to find where to add the script; the page's own bytes are always sent as they are, never this string.
            // ISO-8859-1 has exactly one character for every byte, so positions in the string are also positions in the file.
            // Tags are the same bytes in UTF-8 and similar encodings. They are not found in UTF-16, so those pages are unchanged.
            String startOfPage = new String(input.readNBytes(MAX_SCRIPT_POSITION), ISO_8859_1);
            input.reset();
            Optional<Matcher> insertAfter = Stream.of(HEAD, HTML).map(tag -> tag.matcher(startOfPage)).filter(Matcher::find).findFirst();

            OutputStream out = response.getOutputStream();
            if (insertAfter.isPresent()) {
                byte[] script = "<script src=\"%s\"></script>".formatted(scriptUrl).getBytes(ISO_8859_1);
                response.setContentLengthLong(page.length() + script.length);
                out.write(input.readNBytes(insertAfter.get().end()));
                out.write(script);
            } else {
                response.setContentLengthLong(page.length());
            }
            input.transferTo(out);
        }
    }
}
