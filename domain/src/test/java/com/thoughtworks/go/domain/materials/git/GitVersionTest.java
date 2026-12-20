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
package com.thoughtworks.go.domain.materials.git;

import de.skuzzle.semantic.Version;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

public class GitVersionTest {

    @Test
    public void shouldParseGitVersions() {
        assertThat(GitVersion.parse("git version 1.6.0.2").getVersion())
                .isEqualTo(Version.create(1, 6, 0));

        assertThat(GitVersion.parse("git version 1.5.4.3").getVersion())
                .isEqualTo(Version.create(1, 5, 4));

        assertThat(GitVersion.parse("git version 1.6.0.2.1172.ga5ed0").getVersion())
                .isEqualTo(Version.create(1, 6, 0));

        assertThat(GitVersion.parse("git version 1.6.1 (ubuntu 18.04.1)").getVersion())
                .isEqualTo(Version.create(1, 6, 1));
    }

    @Test
    void shouldParseVendorAndPreReleaseGitVersions() {
        assertThat(GitVersion.parse("git version 2.39.5 (Apple Git-154)\n").getVersion()).isEqualTo(Version.create(2, 39, 5));
        assertThat(GitVersion.parse("git version 2.47.1.windows.2\r\n").getVersion()).isEqualTo(Version.create(2, 47, 1));
        assertThat(GitVersion.parse("git version 2.45.0.rc1").getVersion()).isEqualTo(Version.create(2, 45, 0));
        assertThat(GitVersion.parse("git version 2.45.0.123.gabcdef").getVersion()).isEqualTo(Version.create(2, 45, 0));
        assertThat(GitVersion.parse("git version 2.45").getVersion()).isEqualTo(Version.create(2, 45, 0));
    }

    @Test
    void shouldNotParseVersionsOtherThanFromTheStartOfOutput() {
        assertThatExceptionOfType(RuntimeException.class).isThrownBy(() -> GitVersion.parse("warning: something\ngit version 2.45.0"));
        assertThatExceptionOfType(RuntimeException.class).isThrownBy(() -> GitVersion.parse("not git version 2.45.0"));
    }

    @Test
    public void shouldThowExceptionWhenGitVersionCannotBeParsed() {
        String invalidGitVersion = "git version ga5ed0asdasd.ga5ed0";
        assertThatExceptionOfType(RuntimeException.class)
                .isThrownBy(() -> GitVersion.parse(invalidGitVersion))
                .withMessage("cannot parse git version : " + invalidGitVersion);
    }

    @Test
    void shouldReturnTrueIfVersionIsGreaterThanOrEqualToMinimum() {
        assertThat(GitVersion.parse("git version 2.11.0").isMinimumSupportedVersionOrHigher()).isTrue();
        assertThat(GitVersion.parse("git version 2.53.0").isMinimumSupportedVersionOrHigher()).isTrue();
    }

    @Test
    void shouldReturnFalseIfVersionLowerThanMinimum() {
        assertThat(GitVersion.parse("git version 2.10.5").isMinimumSupportedVersionOrHigher()).isFalse();
        assertThat(GitVersion.parse("git version 1.9.0").isMinimumSupportedVersionOrHigher()).isFalse();
    }

}
