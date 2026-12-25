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

package com.thoughtworks.go.server.service;

import com.thoughtworks.go.config.*;
import com.thoughtworks.go.config.registry.ConfigElementImplementationRegistry;
import com.thoughtworks.go.util.ConfigElementImplementationRegistryMother;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.stubbing.Answer;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static com.thoughtworks.go.util.CachedDigestUtils.sha512_256Hex;
import static java.lang.String.format;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class EntityHashesTest {
    private EntityHashes hashes;

    @BeforeEach
    void setup() {
        hashes = new EntityHashes(ConfigElementImplementationRegistryMother.withNoPlugins());
    }

    @Test
    void digest_Strings() {
        assertEquals(sha512_256Hex("a/b/c"), hashes.digest("a", "b", "c"));
    }

    @Test
    void digestDomainNonConfigEntity() {
        assertEquals(sha512_256Hex("{\"hello\":\"world\"}"), hashes.digestDomainNonConfigEntity(Map.of("hello", "world")));
    }

    @Test
    void digestDomainConfigEntity_ArtifactConfigVariesByContent() {
        assertEquals(hashes.digestDomainConfigEntity(artifactConfig("dir", 10.0, 20.0)), hashes.digestDomainConfigEntity(artifactConfig("dir", 10.0, 20.0)));
        assertEquals(5, Stream.of(
            new ArtifactConfig(),
            artifactConfig("dir", 10.0, 20.0),
            artifactConfig("other", 10.0, 20.0),
            artifactConfig("dir", 11.0, 20.0),
            artifactConfig("dir", 10.0, 21.0)
        ).map(hashes::digestDomainConfigEntity).distinct().count());
    }

    private static ArtifactConfig artifactConfig(String directory, Double purgeStart, Double purgeUpto) {
        return new ArtifactConfig()
            .setArtifactsDir(new ArtifactDirectory(directory))
            .setPurgeSettings(new PurgeSettings().setPurgeStart(new PurgeStart(purgeStart)).setPurgeUpto(new PurgeUpto(purgeUpto)));
    }

    @Nested
    class ConfigEntities {
        @BeforeEach
        void setup() {
            final MagicalGoConfigXmlWriter writer = mock(MagicalGoConfigXmlWriter.class);

            hashes = new EntityHashes(mock(ConfigElementImplementationRegistry.class)) {
                @Override
                protected String serializeDomainEntity(Object domainObject) {
                    return writer.toXmlPartial(domainObject);
                }
            };

            // mocking this as we aren't testing the XML serialization; that's supposed to be an abstraction!
            when(writer.toXmlPartial(any())).thenAnswer((Answer<String>) invocation -> {
                final AdminUser user = invocation.getArgument(0);
                return user.getName().toString();
            });
        }

        @Test
        void digest_Entities() {
            final String expected = sha512_256Hex(format("%s/%s",
                    sha512_256Hex("bilbo"),
                    sha512_256Hex("baggins")
            ));

            assertEquals(expected, hashes.digest(
                    List.of(
                            new AdminUser("bilbo"),
                            new AdminUser("baggins")
                    )
            ));
        }

        @Test
        void digestDomainConfigEntity() {
            assertEquals(sha512_256Hex("bilbo"), hashes.digestDomainConfigEntity(new AdminUser("bilbo")));
        }
    }
}