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
package com.thoughtworks.go.server.service.materials;

import com.thoughtworks.go.config.materials.SubprocessExecutionContext;
import com.thoughtworks.go.config.materials.tfs.TfsMaterial;
import com.thoughtworks.go.domain.materials.Modification;
import com.thoughtworks.go.domain.materials.Revision;
import com.thoughtworks.go.util.SystemEnvironment;

import java.io.File;
import java.util.List;

import static com.thoughtworks.go.util.SystemEnvironment.TFS_CONFIG_REPOSITORIES_ENABLED;

public class TfsPoller implements MaterialPoller<TfsMaterial> {

    @Override
    public List<Modification> latestModification(TfsMaterial material, File baseDir, SubprocessExecutionContext execCtx) {
        return material.latestModification(baseDir, execCtx);
    }

    @Override
    public List<Modification> modificationsSince(TfsMaterial material, File baseDir, Revision revision, SubprocessExecutionContext execCtx) {
        return material.modificationsSince(baseDir, revision, execCtx);
    }

    @Override
    public void checkout(TfsMaterial material, File baseDir, Revision revision, SubprocessExecutionContext execCtx) {
        if (!new SystemEnvironment().get(TFS_CONFIG_REPOSITORIES_ENABLED)) {
            throw new UnsupportedOperationException("TFS configuration repositories are insecure, deprecated, and disabled by default. To enable them, set the system property '%s=true' on the GoCD server.".formatted(TFS_CONFIG_REPOSITORIES_ENABLED.propertyName()));
        }
        material.checkout(baseDir, revision, execCtx);
    }
}
