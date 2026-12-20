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

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.thoughtworks.go.util.ExceptionUtils.bomb;

/**
 * The version of the local git client, parsed from {@code git version} output, which has no machine-readable form.
 * <p>
 * Only the leading {@code major.minor[.patch]} is used; whatever follows varies by build and is ignored, e.g.
 * {@code 2.39.5 (Apple Git-154)}, {@code 2.47.1.windows.2}, {@code 2.45.0.rc1} or {@code 2.45.0.123.gabcdef}.
 * <p>
 * Gate only <em>client-side</em> features on this, via a named predicate per feature. Behaviour that also depends on
 * the remote (protocol capabilities, server config) should be attempted with a fallback instead.
 */
public class GitVersion {
    private static final Pattern GIT_VERSION_PATTERN = Pattern.compile("^git version (\\d+)\\.(\\d+)(?:\\.(\\d+))?");
    private static final Version MINIMUM_SUPPORTED_VERSION = Version.create(2, 11, 0);

    private final Version version;

    private GitVersion(Version parsedVersion) {
        this.version = parsedVersion;
    }

    public static GitVersion parse(String versionFromConsoleOutput) {
        Matcher m = GIT_VERSION_PATTERN.matcher(versionFromConsoleOutput.strip());
        if (!m.lookingAt()) {
            throw bomb("cannot parse git version : " + versionFromConsoleOutput);
        }
        return new GitVersion(Version.create(
            Integer.parseInt(m.group(1)),
            Integer.parseInt(m.group(2)),
            m.group(3) == null ? 0 : Integer.parseInt(m.group(3))
        ));
    }

    public boolean isMinimumSupportedVersionOrHigher() {
        return version.compareTo(MINIMUM_SUPPORTED_VERSION) >= 0;
    }

    public Version getVersion() {
        return version;
    }
}
