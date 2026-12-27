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

import com.thoughtworks.go.config.materials.tfs.TfsMaterial;
import com.thoughtworks.go.domain.materials.TestSubprocessExecutionContext;
import com.thoughtworks.go.domain.materials.mercurial.StringRevision;
import com.thoughtworks.go.util.SystemEnvironment;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.File;

import static com.thoughtworks.go.util.SystemEnvironment.TFS_CONFIG_REPOSITORIES_ENABLED;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class TfsPollerTest {
    private final TfsMaterial material = mock(TfsMaterial.class);
    private final StringRevision revision = new StringRevision("1");
    private final TestSubprocessExecutionContext execCtx = new TestSubprocessExecutionContext(true);

    @AfterEach
    void tearDown() {
        new SystemEnvironment().reset(TFS_CONFIG_REPOSITORIES_ENABLED);
    }

    @Test
    void shouldNotCheckoutByDefault() {
        assertThatThrownBy(() -> new TfsPoller().checkout(material, new File("folder"), revision, execCtx))
            .hasMessageContaining("gocd.config.repositories.tfs.enabled=true");

        verifyNoInteractions(material);
    }

    @Test
    void shouldCheckoutWhenEnabled() {
        new SystemEnvironment().set(TFS_CONFIG_REPOSITORIES_ENABLED, true);

        new TfsPoller().checkout(material, new File("folder"), revision, execCtx);

        verify(material).checkout(new File("folder"), revision, execCtx);
    }
}
