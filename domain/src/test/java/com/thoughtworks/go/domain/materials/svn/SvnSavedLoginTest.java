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
package com.thoughtworks.go.domain.materials.svn;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SvnSavedLoginTest {
    @Test
    void shouldAddPasswordToLoginSavedBySubversion() {
        try (SvnSavedLogin login = new SvnSavedLogin("bob", "pässword", this::saveLogin)) {
            assertThat(login.configDir().resolve("auth/svn.simple/main")).hasContent("""
                K 15
                svn:realmstring
                V 22
                <svn://main:3690> main
                K 8
                username
                V 3
                bob
                K 8
                passtype
                V 6
                simple
                K 8
                password
                V 9
                pässword
                END
                """);
        }
    }

    @Test
    void shouldSupportServersWhichDoNotNeedALogin() {
        try (SvnSavedLogin login = new SvnSavedLogin("bob", "password", configDir -> {})) {
            assertThat(login.configDir()).isEmptyDirectory();
        }
    }

    @Test
    void shouldDeleteConfigDirWhenClosed() {
        SvnSavedLogin login = new SvnSavedLogin("bob", "password", this::saveLogin);
        login.close();
        assertThat(login.configDir()).doesNotExist();
    }

    @Test
    void shouldDeleteConfigDirWhenLoginFails() {
        AtomicReference<Path> usedConfigDir = new AtomicReference<>();
        assertThatThrownBy(() -> new SvnSavedLogin("bob", "password", configDir -> {
            usedConfigDir.set(configDir);
            throw new RuntimeException("login failed");
        })).hasMessage("login failed");
        assertThat(usedConfigDir.get()).doesNotExist();
    }

    private void saveLogin(Path configDir) {
        try {
            Files.createDirectories(configDir.resolve("auth/svn.simple"));
            Files.writeString(configDir.resolve("auth/svn.simple/main"), "K 15\nsvn:realmstring\nV 22\n<svn://main:3690> main\nK 8\nusername\nV 3\nbob\nEND\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
