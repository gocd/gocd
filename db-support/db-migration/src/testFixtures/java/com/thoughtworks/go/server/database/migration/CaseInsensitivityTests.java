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

package com.thoughtworks.go.server.database.migration;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static com.thoughtworks.go.config.CaseInsensitiveString.cis;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Users are found by the database, but their permissions by {@link com.thoughtworks.go.config.CaseInsensitiveString},
 * so names it considers equal must also be the same user to the database.
 */
@SuppressWarnings("SpellCheckingInspection")
public interface CaseInsensitivityTests {
    Connection migratedConnection() throws SQLException;

    @ParameterizedTest
    @CsvSource({"adam, ADAM", "josé, JOSÉ", "jose, josé", "mike, miKe"})
    default void shouldMatchNamesAsCaseInsensitiveString(String name, String other) throws SQLException {
        assertThat(isSameUser(name, other)).isEqualTo(cis(name).equals(cis(other)));
    }

    @ParameterizedTest
    @CsvSource({"smith, ſmith", "admin, admın", "ismail, İsmail"})
    default void shouldNotTreatDifferentUsersAsEqual(String name, String other) throws SQLException {
        // Some databases consider these the same
        if (!isSameUser(name, other)) {
            assertThat(cis(name)).isNotEqualTo(cis(other));
        }
    }

    private boolean isSameUser(String name, String other) throws SQLException {
        try (Connection connection = migratedConnection();
             PreparedStatement delete = connection.prepareStatement("DELETE FROM users");
             PreparedStatement insert = connection.prepareStatement("INSERT INTO users (name) VALUES (?)");
             PreparedStatement select = connection.prepareStatement("SELECT 1 FROM users WHERE name = ?")) {
            delete.executeUpdate();
            insert.setString(1, name);
            insert.executeUpdate();
            select.setString(1, other);
            try (ResultSet results = select.executeQuery()) {
                return results.next();
            }
        }
    }
}
