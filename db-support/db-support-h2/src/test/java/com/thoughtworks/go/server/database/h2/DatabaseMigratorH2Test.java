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

import com.thoughtworks.go.server.database.migration.CaseInsensitivityTests;
import com.thoughtworks.go.server.database.migration.DatabaseMigrator;
import org.apache.commons.dbcp2.BasicDataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;


class DatabaseMigratorH2Test implements CaseInsensitivityTests {

    private static BasicDataSource dataSource;

    @BeforeAll
    static void migrate() throws SQLException {
        dataSource = new BasicDataSource();
        dataSource.setUrl("jdbc:h2:mem:migration-test;DB_CLOSE_DELAY=0");
        dataSource.setUsername("sa");
        dataSource.setPassword("");

        assertThat(tableList()).isEmpty();

        try (Connection connection = dataSource.getConnection()) {
            new DatabaseMigrator().migrate(connection);
        }
    }

    @AfterAll
    static void destroyDatasource() throws SQLException {
        dataSource.close();
    }

    @Test
    void shouldMigrate() throws SQLException {
        // assert a few tables
        assertThat(tableList())
                .isNotEmpty()
                .contains("USERS")
                .contains("PIPELINES")
                .contains("STAGES")
                .contains("BUILDS");
    }

    @Override
    public Connection migratedConnection() throws SQLException {
        return dataSource.getConnection();
    }

    private static List<String> tableList() throws SQLException {
        List<String> tables = new ArrayList<>();

        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            statement.execute("SELECT TABLE_NAME FROM INFORMATION_SCHEMA.tables WHERE table_schema = 'PUBLIC' and table_type='TABLE';");
            ResultSet resultSet = statement.getResultSet();
            while (resultSet.next()) {
                String tableName = resultSet.getString("TABLE_NAME");
                tables.add(tableName);
            }
        }

        return tables;
    }
}
