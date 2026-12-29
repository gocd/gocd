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
import com.thoughtworks.go.server.database.ConnectionManager.H2DefaultDataSourceProvider;
import org.apache.commons.dbcp2.BasicDataSource;
import org.apache.commons.dbcp2.ConnectionFactory;
import org.apache.commons.dbcp2.PoolableConnectionFactory;
import org.jetbrains.annotations.VisibleForTesting;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.io.File;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.atomic.AtomicBoolean;

public class H2DefaultDataSource implements H2DefaultDataSourceProvider {

    private static final String DEFAULT_DB_DIRECTORY = "./db/h2db";
    private static final String DEFAULT_DB_NAME = "cruise";
    private static final long MIN_DEFAULT_CACHE_SIZE_KB = 128 * 1024; // 128MB
    private static final long DEFAULT_CACHE_SIZE_KB_PER_GB_OF_HEAP = 64 * 1024; // 64MB

    @Override
    public BasicDataSource create(DbProperties properties) {
        return create(properties, DEFAULT_DB_DIRECTORY);
    }

    @VisibleForTesting
    BasicDataSource create(DbProperties properties, String dbDirectory) {
        long cacheSizeKB = Long.getLong("go.db.h2.cache.size.kb", defaultCacheSizeKB(Runtime.getRuntime().maxMemory()));
        BasicDataSource basicDataSource = new ShutdownOnCloseDataSource(cacheSizeKB);
        File dbDir = new File(dbDirectory);
        if (!dbDir.exists()) {
            dbDir.mkdirs();
        }

        String defaultH2Url = String.join(";",
            "jdbc:h2:file:" + dbDirectory + '/' + DEFAULT_DB_NAME,
            "DB_CLOSE_ON_EXIT=FALSE" // do not close the DB via H2's own JVM shutdown hook; we SHUTDOWN when the pool is closed
        );

        basicDataSource.setUrl(defaultH2Url);
        basicDataSource.setUsername(properties.user().isBlank() ? "sa" : properties.user());
        basicDataSource.setPassword(properties.password().strip());
        return basicDataSource;
    }

    /**
     * H2 documents a default of 64MB per GB of heap, but does not apply it to MVStore databases, which get 16MB.
     */
    @VisibleForTesting
    static long defaultCacheSizeKB(long maxHeapBytes) {
        long scaledCacheSizeKB = Math.round(bytesToGB(maxHeapBytes) * DEFAULT_CACHE_SIZE_KB_PER_GB_OF_HEAP);
        return Math.max(MIN_DEFAULT_CACHE_SIZE_KB, scaledCacheSizeKB);
    }

    private static double bytesToGB(long bytes) {
        return bytes / (1024.0 * 1024 * 1024);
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
    private static class ShutdownOnCloseDataSource extends BasicDataSource {
        private static final Logger LOG = LoggerFactory.getLogger(ShutdownOnCloseDataSource.class);
        private final AtomicBoolean shutdownRequired = new AtomicBoolean(false);
        private final long cacheSizeKB;

        ShutdownOnCloseDataSource(long cacheSizeKB) {
            this.cacheSizeKB = cacheSizeKB;
        }

        @Override
        protected DataSource createDataSource() throws SQLException {
            DataSource dataSource = super.createDataSource();
            shutdownRequired.set(true);
            return dataSource;
        }

        /**
         * Called once, when creating the pool. These apply to the whole database, but H2 would set them again for every
         * connection if in the URL or properties; discarding reusable query results and, for the size, the entire cache.
         */
        @Override
        protected PoolableConnectionFactory createPoolableConnectionFactory(ConnectionFactory connectionFactory) throws SQLException {
            try (Connection connection = connectionFactory.createConnection();
                 Statement statement = connection.createStatement()) {
                statement.execute("SET DB_CLOSE_DELAY -1"); // do not close the DB when the connection pool is empty
                statement.execute("SET CACHE_SIZE " + cacheSizeKB);
            }
            return super.createPoolableConnectionFactory(connectionFactory);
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
                    LOG.info("Shutting down H2 database.");
                    statement.execute("SHUTDOWN");
                }
            } catch (SQLException | RuntimeException e) {
                LOG.warn("Could not cleanly shut down H2 database; recently committed changes may not have been persisted.", e);
            }
        }
    }
}
