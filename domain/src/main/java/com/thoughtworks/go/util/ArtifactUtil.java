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
package com.thoughtworks.go.util;

import java.util.Locale;
import java.util.regex.Pattern;

public class ArtifactUtil {
    public static final String CRUISE_OUTPUT_FOLDER = "cruise-output";
    public static final String PLUGGABLE_ARTIFACT_METADATA_FOLDER = "pluggable-artifact-metadata";

    public static final String CONSOLE_LOG_FILE_NAME = "console.log";
    public static final String CONSOLE_LOG_FILE_RELATIVE_PATH = CRUISE_OUTPUT_FOLDER + "/" + CONSOLE_LOG_FILE_NAME;

    public static final String MD5_CHECKSUM_FILENAME = "md5.checksum";

    private static final Pattern FOLDER_FORMAT_SUFFIX = Pattern.compile("\\.(html|json|zip)$");

    public static boolean isConsoleOutput(String filePath) {
        return CONSOLE_LOG_FILE_RELATIVE_PATH.equalsIgnoreCase(filePath);
    }

    public static boolean artifactDirectoryIsSystemManaged(String filePath) {
        return filePath.equals(CRUISE_OUTPUT_FOLDER) || filePath.equals(PLUGGABLE_ARTIFACT_METADATA_FOLDER);
    }

    /**
     * @return whether the path is within a system managed folder, or is a listing or zip of the entire job, which includes them
     */
    public static boolean artifactPathIncludesSystemManaged(String filePath) {
        String path = artifactFolderPathFrom(filePath).toLowerCase(Locale.ROOT);
        return path.isEmpty() || path.startsWith(CRUISE_OUTPUT_FOLDER) || path.startsWith(PLUGGABLE_ARTIFACT_METADATA_FOLDER);
    }

    public static String artifactFolderPathFrom(String filePath) {
        return FOLDER_FORMAT_SUFFIX.matcher(filePath).replaceFirst("");
    }
}
