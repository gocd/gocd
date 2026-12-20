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

import com.thoughtworks.go.config.CaseInsensitiveString;
import com.thoughtworks.go.config.PipelineConfig;
import com.thoughtworks.go.config.SecretParams;
import com.thoughtworks.go.config.materials.MaterialConfigs;
import com.thoughtworks.go.config.materials.Materials;
import com.thoughtworks.go.config.materials.git.GitMaterial;
import com.thoughtworks.go.config.materials.mercurial.HgMaterialConfig;
import com.thoughtworks.go.config.materials.svn.SvnMaterial;
import com.thoughtworks.go.config.materials.svn.SvnMaterialConfig;
import com.thoughtworks.go.domain.materials.git.GitCommand;
import com.thoughtworks.go.domain.materials.svn.Subversion;
import com.thoughtworks.go.domain.materials.svn.SvnExternal;
import com.thoughtworks.go.helper.FilterMother;
import com.thoughtworks.go.helper.GitRepoContainingSubmodule;
import com.thoughtworks.go.helper.MaterialConfigsMother;
import com.thoughtworks.go.helper.SvnTestRepoWithExternal;
import com.thoughtworks.go.server.caching.GoCache;
import com.thoughtworks.go.util.command.UrlArgument;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.org.webcompere.systemstubs.jupiter.SystemStub;
import uk.org.webcompere.systemstubs.jupiter.SystemStubsExtension;
import uk.org.webcompere.systemstubs.properties.SystemProperties;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static com.thoughtworks.go.helper.MaterialConfigsMother.svnMaterialConfig;
import static com.thoughtworks.go.helper.MaterialsMother.svnMaterial;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@ExtendWith(SystemStubsExtension.class)
public class MaterialExpansionServiceTest {

    private static SvnTestRepoWithExternal svnRepo;
    private MaterialExpansionService materialExpansionService;

    @SystemStub
    SystemProperties systemProperties;
    @Mock
    private GoCache goCache;
    @Mock
    private MaterialConfigConverter materialConfigConverter;
    @Mock
    private SecretParamResolver secretParamResolver;

    @BeforeAll
    public static void copyRepository(@TempDir Path tempDir) throws IOException {
        svnRepo = new SvnTestRepoWithExternal(tempDir);
    }

    @BeforeEach
    public void setUp() {
        materialExpansionService = new MaterialExpansionService(goCache, materialConfigConverter, secretParamResolver);
    }

    @Test
    public void shouldExpandMaterialConfigsForScheduling() {
        PipelineConfig pipelineConfig = new PipelineConfig();
        HgMaterialConfig hg = MaterialConfigsMother.hgMaterialConfig();
        pipelineConfig.addMaterialConfig(hg);

        MaterialConfigs materialConfigs = materialExpansionService.expandMaterialConfigsForScheduling(pipelineConfig.materialConfigs());

        assertThat(materialConfigs.size()).isEqualTo(1);
        assertThat(materialConfigs.getFirst()).isEqualTo(hg);
    }

    @Test
    public void shouldExpandMaterialForScheduling() {
        HgMaterialConfig hg = MaterialConfigsMother.hgMaterialConfig();

        MaterialConfigs materialConfigs = new MaterialConfigs();
        materialExpansionService.expandForScheduling(hg, materialConfigs);

        assertThat(materialConfigs.size()).isEqualTo(1);
        assertThat(materialConfigs.getFirst()).isEqualTo(hg);
    }

    @Test
    public void shouldExpandSvnMaterialWithExternalsIntoMultipleSvnMaterialsWhenExpandingForScheduling() {
        SvnMaterialConfig svn = svnMaterialConfig(svnRepo.projectRepositoryUrl(), "mainRepo");
        SvnMaterialConfig svnExt = svnMaterialConfig(svnRepo.externalRepositoryUrl(), "mainRepo/end2end", null);

        PipelineConfig pipelineConfig = new PipelineConfig();
        pipelineConfig.addMaterialConfig(svn);

        String cacheKeyForSvn = materialExpansionService.cacheKeyForSubversionMaterialCommand(svn.getFingerprint());
        String cacheKeyForSvnExt = materialExpansionService.cacheKeyForSubversionMaterialCommand(svnExt.getFingerprint());
        when(goCache.get(cacheKeyForSvn)).thenReturn(null);

        MaterialConfigs materialConfigs = materialExpansionService.expandMaterialConfigsForScheduling(pipelineConfig.materialConfigs());

        assertThat(materialConfigs.size()).isEqualTo(2);
        assertThat(materialConfigs.getFirst()).isEqualTo(svn);
        assertThat(materialConfigs.getLast()).isEqualTo(svnExt);
    }

    @Test
    public void shouldExpandSvnMaterialWithFolders() {
        SvnMaterialConfig svn = svnMaterialConfig(svnRepo.projectRepositoryUrl(), null);
        SvnMaterialConfig svnExt = svnMaterialConfig(svnRepo.externalRepositoryUrl(), "end2end");
        svnExt.setName((CaseInsensitiveString) null);
        PipelineConfig pipelineConfig = new PipelineConfig();
        pipelineConfig.addMaterialConfig(svn);
        String cacheKeyForSvn = materialExpansionService.cacheKeyForSubversionMaterialCommand(svn.getFingerprint());
        String cacheKeyForSvnExt = materialExpansionService.cacheKeyForSubversionMaterialCommand(svnExt.getFingerprint());
        when(goCache.get(cacheKeyForSvn)).thenReturn(null);

        MaterialConfigs materialConfigs = materialExpansionService.expandMaterialConfigsForScheduling(pipelineConfig.materialConfigs());

        assertThat(materialConfigs.size()).isEqualTo(2);
        assertThat(materialConfigs.getFirst()).isEqualTo(svn);
        assertThat(materialConfigs.getLast()).isEqualTo(svnExt);
        assertThat(materialConfigs.getLast().filter()).isEqualTo(svn.filter());
    }

    @Test
    public void shouldNotExpandSVNExternalsIfCheckExternalsIsFalse() {
        PipelineConfig pipelineConfig = new PipelineConfig();

        SvnMaterialConfig svn = svnMaterialConfig(svnRepo.projectRepositoryUrl(), null);
        svn.setConfigAttributes(Map.of(SvnMaterialConfig.CHECK_EXTERNALS, String.valueOf(false)));
        pipelineConfig.addMaterialConfig(svn);

        String cacheKeyForSvn = materialExpansionService.cacheKeyForSubversionMaterialCommand(svn.getFingerprint());

        MaterialConfigs materialConfigs = materialExpansionService.expandMaterialConfigsForScheduling(pipelineConfig.materialConfigs());

        assertThat(materialConfigs.size()).isEqualTo(1);
        assertThat(materialConfigs.getFirst()).isEqualTo(svn);
    }

    @Test
    public void shouldNotExpandGitSubmodulesIntoMultipleMaterialsWhenExpandingGitMaterialForScheduling(@TempDir Path tempDir) throws Exception {
        systemProperties.set(GitCommand.GIT_SUBMODULE_ALLOW_FILE_PROTOCOL, "Y");
        GitRepoContainingSubmodule submoduleRepos = new GitRepoContainingSubmodule(tempDir);
        submoduleRepos.addSubmodule("submodule-1", "sub1");
        GitMaterial gitMaterial = new GitMaterial(submoduleRepos.mainRepo().getUrl());
        when(materialConfigConverter.toMaterials(new MaterialConfigs(gitMaterial.config()))).thenReturn(new Materials(gitMaterial));

        Materials materials = new Materials();
        materialExpansionService.expandForScheduling(gitMaterial, materials);

        assertThat(materials.size()).isEqualTo(1);
        assertThat(materials.getFirst()).isEqualTo(gitMaterial);
    }

    @Test
    public void shouldExpandSvnMaterialWithExternalsIntoMultipleSvnMaterialsWhenExpandingForHistory() {
        SvnMaterial svn = svnMaterial(svnRepo.projectRepositoryUrl(), "mainRepo", "user1", "pass1", true, "*.doc");
        SvnMaterial expectedExternalSvnMaterial = new SvnMaterial(svnRepo.externalRepositoryUrl(), "user1", "pass1", true, "mainRepo/" + svnRepo.externalMaterial().getFolder());

        expectedExternalSvnMaterial.setFilter(FilterMother.filterFor("*.doc"));
        when(materialConfigConverter.toMaterials(new MaterialConfigs(svn.config(), expectedExternalSvnMaterial.config()))).thenReturn(new Materials(svn, expectedExternalSvnMaterial));

        Materials materials = new Materials();
        materialExpansionService.expandForScheduling(svn, materials);

        assertThat(materials.size()).isEqualTo(2);
        assertThat(materials.getFirst()).isEqualTo(svn);
        assertThat(((SvnMaterial) materials.getLast()).getUrl()).endsWith("end2end/");
    }

    @Test
    public void shouldOnlyShareCredentialsWithSvnExternalsOnTheSameServer() {
        SvnMaterialConfig svn = new SvnMaterialConfig();
        svn.setUrl("https://svn.example.com/repo/trunk");
        svn.setUserName("user");
        svn.setPassword("pass");
        svn.setCheckExternals(true);

        Subversion subversion = mock(Subversion.class);
        when(subversion.getUrl()).thenReturn(new UrlArgument(svn.getUrl()));
        when(subversion.getAllExternalURLs()).thenReturn(List.of(
            new SvnExternal("same", "https://SVN.example.com/other-repo/trunk"),
            new SvnExternal("other-host", "https://evil.example.com/repo"),
            new SvnExternal("other-scheme", "http://svn.example.com/repo"),
            new SvnExternal("other-port", "https://svn.example.com:8443/repo")
        ));
        when(goCache.get(materialExpansionService.cacheKeyForSubversionMaterialCommand(svn.getFingerprint()))).thenReturn(subversion);

        MaterialConfigs materialConfigs = new MaterialConfigs();
        materialExpansionService.expandForScheduling(svn, materialConfigs);

        assertThat(materialConfigs).hasSize(5);
        SvnMaterialConfig sameServer = (SvnMaterialConfig) materialConfigs.get(1);
        assertThat(sameServer.getUserName()).isEqualTo("user");
        assertThat(sameServer.getPassword()).isEqualTo("pass");
        for (int i = 2; i < materialConfigs.size(); i++) {
            SvnMaterialConfig otherServer = (SvnMaterialConfig) materialConfigs.get(i);
            assertThat(otherServer.getUserName()).as(otherServer.getUrl()).isNull();
            assertThat(otherServer.getPassword()).as(otherServer.getUrl()).isNull();
        }
    }

    @Test
    public void shouldResolveSvnMaterialIfPasswordContainsSecretParams() {
        SvnMaterial svn = svnMaterial(svnRepo.projectRepositoryUrl(), "mainRepo", "user1", "{{SECRET:[key][pass]}}", true, "*.doc");
        SvnMaterial expectedExternalSvnMaterial = new SvnMaterial(svnRepo.externalRepositoryUrl(), "user1", "pass1", true, "mainRepo/" + svnRepo.externalMaterial().getFolder());

        expectedExternalSvnMaterial.setFilter(FilterMother.filterFor("*.doc"));
        when(materialConfigConverter.toMaterials(new MaterialConfigs(svn.config(), expectedExternalSvnMaterial.config()))).thenReturn(new Materials(svn, expectedExternalSvnMaterial));

        doAnswer(invocation -> {
            SvnMaterial svnMaterial = invocation.getArgument(0);
            SecretParams secretParams = svnMaterial.getSecretParams();
            secretParams.getFirst().setValue("pass1");
            return null;
        }).when(secretParamResolver).resolve(svn);

        materialExpansionService.expandForScheduling(svn, new Materials());

        verify(secretParamResolver).resolve(svn);
    }

    @Test
    public void shouldGenerateCacheKeyForMaterialFingerprint() {
        assertThat(materialExpansionService.cacheKeyForSubversionMaterialCommand("1223423423"))
                .isEqualTo("com.thoughtworks.go.server.service.MaterialExpansionService.$cacheKeyForSvnMaterialCheckExternalCommand.$1223423423");

    }
}
