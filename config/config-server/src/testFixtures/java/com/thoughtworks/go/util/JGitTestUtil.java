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

import org.eclipse.jgit.util.FS;

import java.io.File;

public class JGitTestUtil {
    /**
     * JGit writes temporary files for several seconds while measuring file timestamp resolution in the background, which can't be cancelled.
     * Starting this outside the repository allows tests to safely delete it.
     */
    public static void measureFileTimestampResolutionOutside(File repositoryDir) {
        FS.FileStoreAttributes.setBackground(true);
        FS.getFileStoreAttributes(repositoryDir.getAbsoluteFile().getParentFile().toPath());
    }
}
