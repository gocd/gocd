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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static com.thoughtworks.go.util.CryptoUtils.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

class CryptoUtilsTest {
    @Test
    void sha256HexOfString() {
        assertThat(sha256Hex("")).isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
        assertThat(sha256Hex("Some String")).isEqualTo("7f0fd64653ba0bb1a579ced2b6bf375e916cc60662109ee0c0b24f0a750c3a6c");
        assertThat(sha256Hex("caf\u00e9 \u2713")).isEqualTo("3c15bbb0672ec7f843be05677dce1b0c2fb7e64a16618e498decbbdf3b6cd6e2");
    }

    @Test
    void md5HexOfString() {
        assertThat(md5Hex("")).isEqualTo("d41d8cd98f00b204e9800998ecf8427e");
        assertThat(md5Hex("Some String")).isEqualTo("83beb8c4fa4596c8f7b565d390f494e2");
        assertThat(md5Hex("café ✓")).isEqualTo("4e8d325acd1e4a13220f38ed0dfe9c46");
    }

    @Test
    void md5HexOfStream() throws IOException {
        assertThat(md5Hex(new ByteArrayInputStream("Some String".getBytes(UTF_8)))).isEqualTo("83beb8c4fa4596c8f7b565d390f494e2");
    }

    @Test
    void md5HexWhileCopyingStream() throws IOException {
        ByteArrayOutputStream target = new ByteArrayOutputStream();
        assertThat(md5HexWhileCopying(new ByteArrayInputStream("Some String".getBytes(UTF_8)), target)).isEqualTo("83beb8c4fa4596c8f7b565d390f494e2");
        assertThat(target.toString(UTF_8)).isEqualTo("Some String");
    }

    @Test
    void hexWhileWriting() throws IOException {
        ByteArrayOutputStream target = new ByteArrayOutputStream();
        assertThat(md5HexWhileWriting(target, stream -> stream.write("Some String".getBytes(UTF_8)))).isEqualTo("83beb8c4fa4596c8f7b565d390f494e2");
        assertThat(target.toString(UTF_8)).isEqualTo("Some String");
        assertThat(sha256HexWhileWriting(stream -> stream.write("Some String".getBytes(UTF_8)))).isEqualTo("7f0fd64653ba0bb1a579ced2b6bf375e916cc60662109ee0c0b24f0a750c3a6c");
    }

    @Test
    void sha1Base64UrlOfBytesAndFile(@TempDir Path tempDir) throws IOException {
        assertThat(sha1Base64Url("Some String".getBytes(UTF_8))).isEqualTo("2b5fz4IOiLIXp2D3hplZr0mJjb4");
        assertThat(sha1Base64Url(Files.writeString(tempDir.resolve("file"), "Some String").toFile())).isEqualTo("2b5fz4IOiLIXp2D3hplZr0mJjb4");
    }

    @Test
    void sha256HexOfMultipleByteArrays() {
        assertThat(sha256Hex("Some ".getBytes(UTF_8), "String".getBytes(UTF_8))).isEqualTo("7f0fd64653ba0bb1a579ced2b6bf375e916cc60662109ee0c0b24f0a750c3a6c");
    }

    @Test
    void hmacSha256OfString() {
        assertThat(hmacSha256Hex("key", "Some String")).isEqualTo("bf050fbc1c024ac960de5aad5bd43c4b7ce91a5cbdac7894a5ccad9d2227e2df");
        assertThat(hmacSha256Base64("key", "Some String")).isEqualTo("vwUPvBwCSslg3lqtW9Q8S3zpGly9rHiUpcytnSIn4t8=");
    }

    @Test
    void shouldGenerateDifferentRandomHexOfRequestedByteLength() {
        assertThat(CryptoUtils.secureRandomHex(16))
            .matches("[0-9a-f]{32}")
            .isNotEqualTo(CryptoUtils.secureRandomHex(16));
    }
}
