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

import com.thoughtworks.go.domain.JobIdentifier;
import com.thoughtworks.go.util.CryptoUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.ModelAndView;

import java.io.File;
import java.nio.file.Files;

import static org.assertj.core.api.Assertions.assertThat;

public class FileModelAndViewTest {
    private MockHttpServletResponse response;
    private File existFile;

    @BeforeEach
    public void setUp() throws Exception {
        response = new MockHttpServletResponse();
        existFile = Files.createTempFile("a", ".log").toFile();
        existFile.deleteOnExit();
    }

    @Test
    public void shouldReturnFileViewWhenSha1IsEmpty() {
        FileModelAndView.createFileView(new JobIdentifier("up42", 1, "1", "stage", "1", "job"), existFile, null);
        assertThat(response.getStatus()).isEqualTo(200);
    }

    @Test
    public void shouldReturn304AsStatusCodeWhenSha1IsSameAsProvidedValue() throws Exception {
        ModelAndView modelAndView = FileModelAndView.createFileView(new JobIdentifier("up42", 1, "1", "stage", "1", "job"), existFile, CryptoUtils.sha1Base64Url(existFile));
        modelAndView.getView().render(modelAndView.getModel(), new MockHttpServletRequest(), response);
        assertThat(response.getStatus()).isEqualTo(304);
    }

    @Test
    public void shouldReturnAnErrorMessageForConsoleLogNotFound() {
        assertThat(((ResponseCodeView) FileModelAndView.fileNotFound("cruise-output/console.log").getView()).getContent()).isEqualTo("Console log for this job is unavailable as it may have been purged by Go or "
                + "deleted externally.");
    }

    @Test
    public void shouldReturnAnErrorMessageForNormalFileNotFound() {
        assertThat(((ResponseCodeView) FileModelAndView.fileNotFound("bring/sally/up/bring/sally/down").getView()).getContent()).isEqualTo("Artifact 'bring/sally/up/bring/sally/down' is unavailable as "
                + "it may have been purged by Go or deleted externally.");
    }
}
