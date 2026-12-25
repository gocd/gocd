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

import com.thoughtworks.go.util.FileUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static java.nio.charset.StandardCharsets.UTF_8;

/**
 * Temporary Subversion config directory with a saved login for a single server. Subversion offers credentials from its
 * command line to every server it contacts, including those of externals, but only offers a saved login to the server it
 * was saved for.
 */
class SvnSavedLogin implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(SvnSavedLogin.class);

    private final Path configDir;

    /**
     * @param login connects to the server with the credentials, using the given config directory
     */
    SvnSavedLogin(String username, String password, Consumer<Path> login) {
        try {
            configDir = Files.createTempDirectory("gocd-svn");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        try {
            login.accept(configDir);
            findSavedLogin().ifPresent(path -> savePassword(path, username, password));
        } catch (IOException e) {
            close();
            throw new UncheckedIOException(e);
        } catch (RuntimeException e) {
            close();
            throw e;
        }
    }

    Path configDir() {
        return configDir;
    }

    @Override
    public void close() {
        if (!FileUtil.deleteQuietly(configDir.toFile())) {
            LOG.warn("Unable to delete temporary Subversion config directory {}", configDir);
        }
    }

    /**
     * @return the login saved by Subversion, in a file named after a hash of the realm. Empty if the server did not need a login.
     */
    private Optional<Path> findSavedLogin() throws IOException {
        Path savedLogins = configDir.resolve("auth/svn.simple");
        if (!Files.isDirectory(savedLogins)) {
            return Optional.empty();
        }
        try (Stream<Path> files = Files.list(savedLogins)) {
            return files.findFirst();
        }
    }

    /**
     * Logins are saved by realm, which is only known by the server. So we let Subversion save the login, then add the
     * password, as most builds do not save it themselves. Each key and value in the file is preceded by its length in bytes.
     * See <a href="https://github.com/apache/subversion/blob/trunk/tools/client-side/store-plaintext-password.py">store-plaintext-password.py</a>
     */
    private void savePassword(Path savedLogin, String username, String password) {
        try {
            List<String> lines = Files.readAllLines(savedLogin, UTF_8);
            String realm = lines.get(lines.indexOf("svn:realmstring") + 2);
            Files.delete(savedLogin); // Subversion makes it read-only
            Files.writeString(savedLogin, """
                K 15
                svn:realmstring
                V %d
                %s
                K 8
                username
                V %d
                %s
                K 8
                passtype
                V 6
                simple
                K 8
                password
                V %d
                %s
                END
                """.formatted(lengthOf(realm), realm, lengthOf(username), username, lengthOf(password), password), UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static int lengthOf(String value) {
        return value.getBytes(UTF_8).length;
    }
}
