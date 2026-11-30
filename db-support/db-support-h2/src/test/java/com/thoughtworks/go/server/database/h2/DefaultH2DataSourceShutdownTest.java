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
package com.thoughtworks.go.server.database.h2;

import com.thoughtworks.go.server.database.h2.DefaultH2DataSource.ShutdownOnCloseDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(value = 30, unit = SECONDS)
class DefaultH2DataSourceShutdownTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldPersistCommittedChangesOnCloseEvenIfBackgroundWriterHasNotRunYet() throws Exception {
        // A long write delay means committed changes are only on disk if the database is properly shut down
        ShutdownOnCloseDataSource dataSource = dataSourceFor(dbUrl() + ";WRITE_DELAY=60000");
        execute(dataSource, "CREATE TABLE things (id INT PRIMARY KEY)", "INSERT INTO things VALUES (42)");

        dataSource.close();

        // Inspect a copy of the file, so we read what is on disk rather than attaching to a still-open database
        Path copy = Files.createDirectories(tempDir.resolve("copy"));
        Files.copy(dbFile(), copy.resolve("test.mv.db"));
        try (Connection connection = DriverManager.getConnection("jdbc:h2:file:" + copy.resolve("test") + ";IFEXISTS=TRUE", "sa", "");
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT id FROM things")) {
            assertThat(rs.next()).isTrue();
            assertThat(rs.getInt(1)).isEqualTo(42);
        }
    }

    @Test
    void shouldCloseQuietlyIfDatabaseWasAlreadyShutDown() throws Exception {
        ShutdownOnCloseDataSource dataSource = dataSourceFor(dbUrl());
        execute(dataSource, "CREATE TABLE things (id INT PRIMARY KEY)", "SHUTDOWN");

        dataSource.close();

        assertThat(dataSource.isClosed()).isTrue();
    }

    @Test
    void shouldNotRecreateDatabaseIfItWasShutDownAndRemoved() throws Exception {
        ShutdownOnCloseDataSource dataSource = dataSourceFor(dbUrl());
        execute(dataSource, "CREATE TABLE things (id INT PRIMARY KEY)", "SHUTDOWN");
        Files.delete(dbFile());

        dataSource.close();

        assertThat(dbFile()).doesNotExist();
    }

    @Test
    void shouldNotOpenOrCreateDatabaseIfNeverUsed() throws Exception {
        ShutdownOnCloseDataSource dataSource = dataSourceFor(dbUrl());

        dataSource.close();

        assertThat(dbFile()).doesNotExist();
    }

    @Test
    void shouldShutDownEvenIfAConnectionWasLeakedMidTransaction() throws Exception {
        ShutdownOnCloseDataSource dataSource = dataSourceFor(dbUrl());
        execute(dataSource, "CREATE TABLE things (id INT PRIMARY KEY)");

        Connection leaked = dataSource.getConnection();
        leaked.setAutoCommit(false);
        try (Statement statement = leaked.createStatement()) {
            statement.execute("INSERT INTO things VALUES (1)");
        }

        dataSource.close();

        // H2 forcibly closes other sessions on SHUTDOWN, rolling back their open transaction
        assertThatThrownBy(() -> {
            try (Statement statement = leaked.createStatement()) {
                statement.execute("SELECT 1");
            }
        }).isInstanceOf(SQLException.class);
    }

    @Test
    void shouldBeSafeToCloseMultipleTimes() throws Exception {
        ShutdownOnCloseDataSource dataSource = dataSourceFor(dbUrl());
        execute(dataSource, "CREATE TABLE things (id INT PRIMARY KEY)");

        dataSource.close();
        dataSource.close();

        assertThat(dataSource.isClosed()).isTrue();
    }

    private String dbUrl() {
        return "jdbc:h2:file:" + tempDir.resolve("db").resolve("test") + ";DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE";
    }

    private Path dbFile() {
        return tempDir.resolve("db").resolve("test.mv.db");
    }

    private static ShutdownOnCloseDataSource dataSourceFor(String url) {
        ShutdownOnCloseDataSource dataSource = new ShutdownOnCloseDataSource();
        dataSource.setUrl(url);
        dataSource.setUsername("sa");
        dataSource.setPassword("");
        return dataSource;
    }

    private static void execute(ShutdownOnCloseDataSource dataSource, String... sqls) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            for (String sql : sqls) {
                statement.execute(sql);
            }
        }
    }
}
