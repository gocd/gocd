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

import com.thoughtworks.go.server.database.DbProperties;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.dbcp2.BasicDataSource;

import javax.sql.DataSource;
import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicBoolean;

@UtilityClass
public class DefaultH2DataSource {

    private static final String DEFAULT_DB_DIRECTORY = "./db/h2db";
    private static final String DEFAULT_DB_NAME = "cruise";
    private static final int DEFAULT_CACHE_SIZE_IN_KB_PER_GB_OF_RAM = 128 * 1024; // 128MB

    public static BasicDataSource forBasicConnection(DbProperties properties) {
        BasicDataSource basicDataSource = new ShutdownOnCloseDataSource();
        File defaultDbDir = new File(DEFAULT_DB_DIRECTORY);
        if (!defaultDbDir.exists()) {
            defaultDbDir.mkdirs();
        }

        String defaultH2Url = String.join(";",
            "jdbc:h2:file:" + DEFAULT_DB_DIRECTORY + '/' + DEFAULT_DB_NAME,
            "DB_CLOSE_DELAY=-1", // do not close the DB when the connection pool is empty
            "DB_CLOSE_ON_EXIT=FALSE", // do not close the DB via H2's own JVM shutdown hook; we SHUTDOWN when the pool is closed
            "CACHE_SIZE=" + DEFAULT_CACHE_SIZE_IN_KB_PER_GB_OF_RAM
        );

        basicDataSource.setUrl(defaultH2Url);
        basicDataSource.setUsername(properties.user().isBlank() ? "sa" : properties.user());
        basicDataSource.setPassword(properties.password().strip());
        return basicDataSource;
    }

    /**
     * A pooled data source which, when closed, also cleanly shuts down the embedded H2 database.
     * <p>
     * With {@code DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE}, H2 neither closes the database when the last pooled
     * connection is closed, nor via its own JVM shutdown hook (which historically closed the database while the server
     * was still using it). Per the H2 docs, the application must then execute {@code SHUTDOWN} itself. Otherwise the
     * database is never closed: committed changes still waiting for the background writer ({@code WRITE_DELAY}, 500ms
     * by default) are lost when the JVM exits, the store is not marked as cleanly closed, and the bounded compaction
     * and file shrinking H2 does on close never happen.
     * <p>
     * Shutdown is best-effort, similar to Spring's embedded database shutdown. The pool is closed first so the
     * application cannot borrow new connections; {@code SHUTDOWN} is then run on a dedicated (non-pooled) connection
     * which will not create a database if it no longer exists. H2 bounds how long {@code SHUTDOWN} waits for other
     * sessions (2x {@code LOCK_TIMEOUT}) before forcibly closing them. Any failure is only logged, so as not to fail
     * the rest of shutdown.
     */
    @Slf4j
    static class ShutdownOnCloseDataSource extends BasicDataSource {
        private final AtomicBoolean shutdownRequired = new AtomicBoolean(false);

        @Override
        protected DataSource createDataSource() throws SQLException {
            DataSource dataSource = super.createDataSource();
            shutdownRequired.set(true);
            return dataSource;
        }

        @Override
        public synchronized void close() throws SQLException {
            try {
                super.close();
            } finally {
                if (shutdownRequired.compareAndSet(true, false)) {
                    shutdownDatabase();
                }
            }
        }

        private void shutdownDatabase() {
            try {
                // Never create a new (empty) database just to shut it down, e.g. if the files have since been removed
                addConnectionProperty("IFEXISTS", "TRUE");
                try (Connection connection = createConnectionFactory().createConnection();
                     Statement statement = connection.createStatement()) {
                    log.info("Shutting down H2 database.");
                    statement.execute("SHUTDOWN");
                }
            } catch (SQLException | RuntimeException e) {
                log.warn("Could not cleanly shut down H2 database; recently committed changes may not have been persisted.", e);
            }
        }
    }
}
