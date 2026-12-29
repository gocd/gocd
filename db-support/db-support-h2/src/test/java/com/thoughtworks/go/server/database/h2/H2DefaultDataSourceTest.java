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

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.thoughtworks.go.server.database.DbProperties;
import org.apache.commons.dbcp2.BasicDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

import static java.util.concurrent.TimeUnit.SECONDS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Timeout(value = 30, unit = SECONDS)
class H2DefaultDataSourceTest {

    private static final String SQL_CREATE_TEST_TABLE = "CREATE TABLE things (id INT PRIMARY KEY)";
    private static final String SQL_INSERT_TO_TEST_TABLE = "INSERT INTO things VALUES (42)";

    @TempDir
    Path tempDir;

    private final H2DefaultDataSource provider = new H2DefaultDataSource();
    private final Deque<AutoCloseable> toClose = new ArrayDeque<>();
    private final Logger shutdownLogger = (Logger) LoggerFactory.getLogger(H2DefaultDataSource.class.getName() + "$ShutdownOnCloseDataSource");
    private final ListAppender<ILoggingEvent> shutdownLogs = new ListAppender<>();

    @BeforeEach
    void captureShutdownLogs() {
        shutdownLogs.start();
        shutdownLogger.addAppender(shutdownLogs);
    }

    /**
     * With {@code DB_CLOSE_DELAY=-1} an H2 database stays open (holding its files) until explicitly shut down, so
     * ensure nothing is left open regardless of how a test ends; otherwise the temp dir cannot be deleted on Windows.
     */
    @AfterEach
    void closeEverything() {
        shutdownLogger.detachAppender(shutdownLogs);
        while (!toClose.isEmpty()) {
            try {
                toClose.pop().close();
            } catch (Exception ignore) {
            }
        }
        forceShutdown(dbPath());
    }

    @Test
    void shouldWriteCommittedChangesToDiskOnCloseWithoutWaitingForBackgroundWriter() throws Exception {
        // A long write delay means committed changes are only on disk if the database is properly shut down
        try (BasicDataSource dataSource = dataSource()) {
            execute(dataSource, "SET WRITE_DELAY 60000", SQL_CREATE_TEST_TABLE, SQL_INSERT_TO_TEST_TABLE);
        }

        // Inspect a copy of the file, so we read what is on disk; if shutdown had failed, connecting to the original
        // path would attach to the still-open in-memory database and see the unwritten changes. DB_CLOSE_DELAY=0 means
        // the copy is closed synchronously when this connection is closed.
        Files.createDirectories(copyPath().getParent());
        Files.copy(dbFile(), copyPath().resolveSibling(dbFile().getFileName()));
        //noinspection SqlResolve
        try (Connection connection = DriverManager.getConnection("jdbc:h2:file:" + copyPath() + ";IFEXISTS=TRUE;DB_CLOSE_DELAY=0", "sa", "");
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT id FROM things")) {
            assertThat(rs.next()).isTrue();
            assertThat(rs.getInt(1)).isEqualTo(42);
        }
    }

    @Test
    void shouldNotRecreateDatabaseIfItWasShutDownAndRemoved() throws Exception {
        BasicDataSource dataSource = dataSource();
        execute(dataSource, SQL_CREATE_TEST_TABLE);
        forceShutdown(dbPath());
        Files.delete(dbFile());

        dataSource.close();

        assertThat(dbFile()).doesNotExist();
    }

    @Test
    void shouldNotOpenOrCreateDatabaseIfNeverUsed() throws Exception {
        BasicDataSource dataSource = dataSource();

        dataSource.close();

        assertThat(dbFile()).doesNotExist();
        assertThat(shutdownLogs()).isEmpty();
    }

    @Test
    void shouldShutDownEvenIfAConnectionWasLeakedMidTransaction() throws Exception {
        BasicDataSource dataSource = dataSource();
        execute(dataSource, SQL_CREATE_TEST_TABLE);

        Connection leaked = track(dataSource.getConnection());
        leaked.setAutoCommit(false);
        try (Statement statement = leaked.createStatement()) {
            //noinspection SqlResolve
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
        BasicDataSource dataSource = dataSource();
        execute(dataSource, SQL_CREATE_TEST_TABLE);

        dataSource.close();
        dataSource.close();

        assertThat(dataSource.isClosed()).isTrue();
        assertThat(shutdownLogs()).containsExactly("INFO Shutting down H2 database.");
    }

    @ParameterizedTest
    @CsvSource({"512, 128", "1024, 128", "2048, 128", "4096, 256", "8192, 512", "65536, 4096"})
    void shouldScaleDefaultCacheSizeWithHeap(long heapMB, long expectedCacheMB) {
        assertThat(H2DefaultDataSource.defaultCacheSizeKB(heapMB * 1024 * 1024)).isEqualTo(expectedCacheMB * 1024);
    }

    @Test
    void shouldUseDefaultCacheSize() throws Exception {
        long expectedMB = H2DefaultDataSource.defaultCacheSizeKB(Runtime.getRuntime().maxMemory()) / 1024;

        assertThat(maxCacheSizeMB(dataSource())).isEqualTo(expectedMB);
    }

    @Test
    void shouldAllowCacheSizeToBeConfigured() throws Exception {
        System.setProperty("go.db.h2.cache.size.kb", String.valueOf(48 * 1024));
        try {
            assertThat(maxCacheSizeMB(dataSource())).isEqualTo(48);
        } finally {
            System.clearProperty("go.db.h2.cache.size.kb");
        }
    }

    @Test
    void shouldNotChangeDatabaseSettingsAgainForLaterConnections() throws Exception {
        BasicDataSource dataSource = dataSource();
        try (Connection first = dataSource.getConnection(); Statement statement = first.createStatement()) {
            assertThat(setting(dataSource, "DB_CLOSE_DELAY")).isEqualTo("-1");
            statement.execute("SET CACHE_SIZE " + 48 * 1024);
            statement.execute("SET DB_CLOSE_DELAY 60");

            track(dataSource.getConnection());
            track(dataSource.getConnection());

            assertThat(maxCacheSizeMB(dataSource)).isEqualTo(48);
            assertThat(setting(dataSource, "DB_CLOSE_DELAY")).isEqualTo("60");
        }
    }

    private static long maxCacheSizeMB(BasicDataSource dataSource) throws SQLException {
        return Long.parseLong(setting(dataSource, "info.CACHE_MAX_SIZE"));
    }

    private static String setting(BasicDataSource dataSource, String name) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("SELECT VALUE FROM INFORMATION_SCHEMA.SETTINGS WHERE NAME = '" + name + "'")) {
            assertThat(rs.next()).isTrue();
            return rs.getString(1);
        }
    }

    private List<String> shutdownLogs() {
        return shutdownLogs.list.stream().map(e -> e.getLevel() + " " + e.getFormattedMessage()).toList();
    }

    private Path dbDirectory() {
        return tempDir.resolve("db");
    }

    private Path dbPath() {
        return dbDirectory().resolve("cruise");
    }

    private Path copyPath() {
        return tempDir.resolve("copy").resolve("cruise");
    }

    private Path dbFile() {
        return dbPath().resolveSibling("cruise.mv.db");
    }

    private <T extends AutoCloseable> T track(T closeable) {
        toClose.push(closeable);
        return closeable;
    }

    /**
     * Shuts down the database at the given path if it is (still) open, without creating it if it does not exist.
     * <p>
     * Deliberately does not use a pooled connection: returning a pooled connection killed by {@code SHUTDOWN} makes
     * the pool immediately create a replacement connection, silently reopening the database.
     */
    private static void forceShutdown(Path path) {
        try (Connection connection = DriverManager.getConnection("jdbc:h2:file:" + path + ";IFEXISTS=TRUE", "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute("SHUTDOWN");
        } catch (SQLException ignore) {
            // Does not exist, or already closed and removed
        }
    }

    private BasicDataSource dataSource() {
        return track(provider.create(new DbProperties().user("").password(""), dbDirectory().toString()));
    }

    private static void execute(BasicDataSource dataSource, String... sqls) throws SQLException {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            // SHUTDOWN always waits at least 2x LOCK_TIMEOUT/20 for other sessions, even if there are none (200ms by
            // default), so lower the (persistent) lock timeout to keep the tests fast
            statement.execute("SET DEFAULT_LOCK_TIMEOUT 100");
            for (String sql : sqls) {
                statement.execute(sql);
            }
        }
    }
}
