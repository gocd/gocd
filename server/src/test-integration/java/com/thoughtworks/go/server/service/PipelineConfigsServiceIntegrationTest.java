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
import com.thoughtworks.go.domain.config.Configuration;
import com.thoughtworks.go.plugin.access.artifact.ArtifactMetadataStore;
import com.thoughtworks.go.plugin.api.info.PluginDescriptor;
import com.thoughtworks.go.plugin.domain.artifact.ArtifactPluginInfo;
import com.thoughtworks.go.plugin.domain.artifact.Capabilities;
import com.thoughtworks.go.plugin.domain.common.Metadata;
import com.thoughtworks.go.plugin.domain.common.PluggableInstanceSettings;
import com.thoughtworks.go.plugin.domain.common.PluginConfiguration;
import com.thoughtworks.go.plugin.infra.plugininfo.GoPluginDescriptor;
import com.thoughtworks.go.server.domain.Username;
import com.thoughtworks.go.server.service.result.HttpLocalizedOperationResult;
import com.thoughtworks.go.util.GoConfigFileHelper;
import com.thoughtworks.go.util.TestFileUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.junit.jupiter.SpringExtension;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import static com.thoughtworks.go.config.CaseInsensitiveString.cis;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(SpringExtension.class)
@ContextConfiguration(locations = {
        "classpath:/applicationContext-global.xml",
        "classpath:/applicationContext-dataLocalAccess.xml",
        "classpath:/testPropertyConfigurer.xml",
        "classpath:/spring-all-servlet.xml",
})
public class PipelineConfigsServiceIntegrationTest {
    @Autowired
    private PipelineConfigsService pipelineConfigsService;
    @Autowired
    private GoConfigMigration goConfigMigration;
    @Autowired
    private GoConfigService goConfigService;
    @Autowired
    private RoleConfigService roleConfigService;
    @Autowired
    private GoConfigDao goConfigDao;
    private GoConfigFileHelper configHelper;

    @BeforeEach
    public void setUp() throws Exception {
        configHelper = new GoConfigFileHelper();
        String xml = goConfigMigration.upgradeIfNecessary(TestFileUtil.resourceToString("/data/config_with_pluggable_artifacts_store.xml"));
        setupMetadataForPlugin();

        configHelper.usingCruiseConfigDao(goConfigDao);
        configHelper.onSetUp();
        configHelper.writeXmlToConfigFile(xml);
        goConfigService.forceNotifyListeners();
    }

    @AfterEach
    public void tearDown() {
        configHelper.onTearDown();
        ArtifactMetadataStore.instance().clear();
    }

    @Test
    public void shouldEncryptPluginPropertiesOfPublishTask() throws Exception {
        pipelineConfigsService.updateXml("first",
                groupSnippetWithSecurePropertiesBeforeEncryption(), configHelper.currentConfig().getMd5(),
                new Username("user"), new HttpLocalizedOperationResult());


        PipelineConfig ancestor = goConfigDao.loadConfigHolder().configForEdit.pipelineConfigByName(cis("ancestor"));
        Configuration ancestorPluggablePublishArtifactConfigAfterEncryption = ancestor
                .getExternalArtifactConfigs().getFirst().getConfiguration();
        assertThat(ancestorPluggablePublishArtifactConfigAfterEncryption.getProperty("Image").getValue()).isEqualTo("SECRET");
        assertThat(ancestorPluggablePublishArtifactConfigAfterEncryption.getProperty("Image").getEncryptedValue()).startsWith("AES:");
        assertThat(ancestorPluggablePublishArtifactConfigAfterEncryption.getProperty("Image").getConfigValue()).isNull();
    }

    @Test
    public void shouldEncryptPluginPropertiesOfFetchTask() throws Exception {
        pipelineConfigsService.updateXml("first",
                groupSnippetWithSecurePropertiesBeforeEncryption(), configHelper.currentConfig().getMd5(),
                new Username("user"), new HttpLocalizedOperationResult());


        PipelineConfig child = goConfigDao.loadConfigHolder().configForEdit.pipelineConfigByName(cis("child"));
        Configuration childFetchConfigAfterEncryption = ((FetchPluggableArtifactTask) child
                .getFirst().getJobs().getFirst().tasks().getFirst()).getConfiguration();

        assertThat(childFetchConfigAfterEncryption.getProperty("FetchProperty").getValue()).isEqualTo("SECRET");
        assertThat(childFetchConfigAfterEncryption.getProperty("FetchProperty").getEncryptedValue()).startsWith("AES:");
        assertThat(childFetchConfigAfterEncryption.getProperty("FetchProperty").getConfigValue()).isNull();
    }

    @Test
    public void shouldUpdatePipelineGroupAuthorization() {
        String usernameName = "my-test-user" + UUID.randomUUID();
        String groupName = "my-test-group" + UUID.randomUUID();
        String roleName = "my-test-role" + UUID.randomUUID();

        Username user = new Username(usernameName);
        BasicPipelineConfigs first = new BasicPipelineConfigs(groupName, new Authorization());
        HttpLocalizedOperationResult result = new HttpLocalizedOperationResult();

        //create a group (will use this group to perform update)
        pipelineConfigsService.createGroup(user, first, result);

        //create a valid role to assign it to pipeline group authorization
        roleConfigService.create(user, new RoleConfig(roleName), result);

        List<PipelineConfigs> groupsForUser = pipelineConfigsService.getGroupsForUser(user.getUsername().toString());
        PipelineConfigs groupFromServer = groupsForUser.get(1);

        ViewConfig viewConfig = new ViewConfig(new AdminRole(cis(roleName)));
        OperationConfig operationConfig = new OperationConfig(new AdminRole(cis(roleName)));
        AdminsConfig adminsConfig = new AdminsConfig(new AdminRole(cis(roleName)));
        Authorization authorization = new Authorization(viewConfig, operationConfig, adminsConfig);
        BasicPipelineConfigs toUpdate = new BasicPipelineConfigs(groupName, authorization);

        PipelineConfigs updated = pipelineConfigsService.updateGroup(user, toUpdate, groupFromServer, result);

        assertThat(result.isSuccessful()).isTrue();
        assertThat(updated.getAuthorization().getViewConfig()).isEqualTo(viewConfig);
        assertThat(updated.getAuthorization().getOperationConfig()).isEqualTo(operationConfig);
        assertThat(updated.getAuthorization().getAdminsConfig()).isEqualTo(adminsConfig);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    public void shouldFailToRenamePipelineGroupToNameOfAnotherGroup(boolean differentCase) {
        Username user = new Username("my-test-user" + UUID.randomUUID());
        String groupName = "my-test-group" + UUID.randomUUID();
        String otherGroupName = "my-other-group" + UUID.randomUUID();
        pipelineConfigsService.createGroup(user, new BasicPipelineConfigs(groupName, new Authorization()), new HttpLocalizedOperationResult());
        pipelineConfigsService.createGroup(user, new BasicPipelineConfigs(otherGroupName, new Authorization()), new HttpLocalizedOperationResult());

        PipelineConfigs groupFromServer = goConfigService.getConfigForEditing().findGroup(groupName);
        String newName = differentCase ? otherGroupName.toUpperCase() : otherGroupName;
        HttpLocalizedOperationResult result = new HttpLocalizedOperationResult();
        pipelineConfigsService.updateGroup(user, new BasicPipelineConfigs(newName, new Authorization()), groupFromServer, result);

        assertThat(result.isSuccessful()).isFalse();
        assertThat(goConfigService.getConfigForEditing().findGroup(groupName).getGroup()).isEqualTo(groupName);
        assertThat(goConfigService.getConfigForEditing().getGroups().stream().filter(g -> g.isNamed(otherGroupName)).count()).isEqualTo(1);
    }

    @Test
    public void shouldFailToUpdatePipelineGroupAuthorizationWhenSpecifiedRoleDoesNotExists() {
        String usernameName = "my-test-user" + UUID.randomUUID();
        String groupName = "my-test-group" + UUID.randomUUID();
        String roleName = "non-existing-role";

        Username user = new Username(usernameName);
        BasicPipelineConfigs first = new BasicPipelineConfigs(groupName, new Authorization());
        HttpLocalizedOperationResult result = new HttpLocalizedOperationResult();

        //create a group (will use this group to perform update)
        pipelineConfigsService.createGroup(user, first, result);

        List<PipelineConfigs> groupsForUser = pipelineConfigsService.getGroupsForUser(user.getUsername().toString());
        PipelineConfigs groupFromServer = groupsForUser.get(1);

        ViewConfig viewConfig = new ViewConfig(new AdminRole(cis(roleName)));
        OperationConfig operationConfig = new OperationConfig(new AdminRole(cis(roleName)));
        AdminsConfig adminsConfig = new AdminsConfig(new AdminRole(cis(roleName)));
        Authorization authorization = new Authorization(viewConfig, operationConfig, adminsConfig);
        BasicPipelineConfigs toUpdate = new BasicPipelineConfigs(groupName, authorization);

        PipelineConfigs updated = pipelineConfigsService.updateGroup(user, toUpdate, groupFromServer, result);

        assertThat(result.isSuccessful()).isFalse();
        assertThat(result.message()).contains(String.format("Validations failed for pipelines '%s'.", groupName));

        String expectedError = "Role \"non-existing-role\" does not exist.";

        assertThat(updated.getAuthorization().getViewConfig().errors().getAllOn("roles").getFirst()).isEqualTo(expectedError);
        assertThat(updated.getAuthorization().getOperationConfig().errors().getAllOn("roles").getFirst()).isEqualTo(expectedError);
        assertThat(updated.getAuthorization().getAdminsConfig().errors().getAllOn("roles").getFirst()).isEqualTo(expectedError);
    }

    private void setupMetadataForPlugin() {
        PluginDescriptor pluginDescriptor = GoPluginDescriptor.builder().id("cd.go.artifact.docker.registry").build();
        com.thoughtworks.go.plugin.domain.common.PluginConfiguration buildFile = new com.thoughtworks.go.plugin.domain.common.PluginConfiguration("BuildFile", new Metadata(false, false));
        com.thoughtworks.go.plugin.domain.common.PluginConfiguration image = new com.thoughtworks.go.plugin.domain.common.PluginConfiguration("Image", new Metadata(false, true));
        com.thoughtworks.go.plugin.domain.common.PluginConfiguration tag = new com.thoughtworks.go.plugin.domain.common.PluginConfiguration("Tag", new Metadata(false, false));
        com.thoughtworks.go.plugin.domain.common.PluginConfiguration fetchProperty = new com.thoughtworks.go.plugin.domain.common.PluginConfiguration("FetchProperty", new Metadata(false, true));
        com.thoughtworks.go.plugin.domain.common.PluginConfiguration fetchTag = new com.thoughtworks.go.plugin.domain.common.PluginConfiguration("Tag", new Metadata(false, false));
        com.thoughtworks.go.plugin.domain.common.PluginConfiguration registryUrl = new com.thoughtworks.go.plugin.domain.common.PluginConfiguration("RegistryURL", new Metadata(true, false));
        com.thoughtworks.go.plugin.domain.common.PluginConfiguration username = new com.thoughtworks.go.plugin.domain.common.PluginConfiguration("Username", new Metadata(false, false));
        com.thoughtworks.go.plugin.domain.common.PluginConfiguration password = new PluginConfiguration("Password", new Metadata(false, true));
        PluggableInstanceSettings storeConfigSettings = new PluggableInstanceSettings(List.of(registryUrl, username, password));
        PluggableInstanceSettings publishArtifactSettings = new PluggableInstanceSettings(List.of(buildFile, image, tag));
        PluggableInstanceSettings fetchArtifactSettings = new PluggableInstanceSettings(List.of(fetchProperty, fetchTag));
        ArtifactPluginInfo artifactPluginInfo = new ArtifactPluginInfo(pluginDescriptor, storeConfigSettings, publishArtifactSettings, fetchArtifactSettings, null, new Capabilities());
        ArtifactMetadataStore.instance().setPluginInfo(artifactPluginInfo);
    }

    private String groupSnippetWithSecurePropertiesBeforeEncryption() throws IOException {
        return TestFileUtil.resourceToString("/data/pipeline_group_snippet_with_pluggable_artifacts.xml");
    }

}
