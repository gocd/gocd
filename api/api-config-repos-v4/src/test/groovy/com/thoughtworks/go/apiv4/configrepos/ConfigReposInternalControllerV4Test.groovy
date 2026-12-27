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
package com.thoughtworks.go.apiv4.configrepos

import com.thoughtworks.go.api.SecurityTestTrait
import com.thoughtworks.go.api.spring.ApiAuthorizationHelper
import com.thoughtworks.go.config.*
import com.thoughtworks.go.config.materials.PasswordDeserializer
import com.thoughtworks.go.config.materials.git.GitMaterial
import com.thoughtworks.go.config.materials.mercurial.HgMaterialConfig
import com.thoughtworks.go.config.policy.Allow
import com.thoughtworks.go.config.policy.Policy
import com.thoughtworks.go.config.remote.ConfigRepoConfig
import com.thoughtworks.go.config.remote.ConfigReposConfig
import com.thoughtworks.go.config.remote.PartialConfig
import com.thoughtworks.go.domain.materials.MaterialConfig
import com.thoughtworks.go.domain.materials.Modification
import com.thoughtworks.go.domain.materials.ValidationBean
import com.thoughtworks.go.helper.PipelineConfigMother
import com.thoughtworks.go.security.GoCipher
import com.thoughtworks.go.server.domain.Username
import com.thoughtworks.go.server.materials.MaterialUpdateService
import com.thoughtworks.go.server.service.*
import com.thoughtworks.go.spark.ControllerTrait
import com.thoughtworks.go.spark.NormalUserSecurity
import com.thoughtworks.go.spark.Routes
import com.thoughtworks.go.spark.SecurityServiceTrait
import com.thoughtworks.go.util.SystemEnvironment
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.Mock
import org.mockito.invocation.InvocationOnMock
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.quality.Strictness

import static com.thoughtworks.go.config.CaseInsensitiveString.cis
import static com.thoughtworks.go.domain.packagerepository.ConfigurationPropertyMother.create
import static com.thoughtworks.go.helper.MaterialConfigsMother.hg
import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson
import static org.assertj.core.api.Assertions.assertThat
import static org.mockito.ArgumentMatchers.any
import static org.mockito.ArgumentMatchers.anyString
import static org.mockito.ArgumentMatchers.eq
import static org.mockito.Mockito.inOrder
import static org.mockito.Mockito.mock
import static org.mockito.Mockito.when

@MockitoSettings(strictness = Strictness.LENIENT)
class ConfigReposInternalControllerV4Test implements SecurityServiceTrait, ControllerTrait<ConfigReposInternalControllerV4> {
  private static final String TEST_PLUGIN_ID = "test.configrepo.plugin"
  private static final String TEST_REPO_URL = "https://fakeurl.com"
  private static final String ID_1 = "repo-01"
  private static final String ID_2 = "repo-02"

  @Mock
  ConfigRepoService service

  @Mock
  GoConfigRepoConfigDataSource dataSource

  @Mock
  MaterialUpdateService materialUpdateService

  @Mock
  MaterialConfigConverter converter

  @Mock
  private EnvironmentConfigService environmentConfigService

  @Mock
  private PipelineConfigsService pipelineConfigsService

  @Mock
  private PasswordDeserializer passwordDeserializer

  @Mock
  private MaterialConfigConverter materialConfigConverter

  @Mock
  private SystemEnvironment systemEnvironment

  @Mock
  private SecretParamResolver secretParamResolver

  @Mock
  private EntityHashingService entityHashingService

  @BeforeEach
  void setUp() {
    Policy directives = new Policy()
    directives.add(new Allow("administer", "config_repo", "repo-*"))
    RoleConfig roleConfig = new RoleConfig(cis("role"), new Users(), directives)

    when(goConfigService.rolesForUser(any())).then({ InvocationOnMock invocation ->
      CaseInsensitiveString username = invocation.getArgument(0) as CaseInsensitiveString
      if (username == Username.ANONYMOUS.username) {
        return []
      }
      return [roleConfig]
    })
    when(environmentConfigService.getEnvironmentNames()).thenReturn([])
    when(pipelineConfigsService.getGroupsForUser(anyString())).thenReturn([])
  }

  @Override
  ConfigReposInternalControllerV4 createControllerInstance() {
    new ConfigReposInternalControllerV4(new ApiAuthorizationHelper(securityService, goConfigService), service, dataSource, materialUpdateService, converter, environmentConfigService, pipelineConfigsService, goConfigService, passwordDeserializer, materialConfigConverter, systemEnvironment, secretParamResolver, entityHashingService)
  }

  @Nested
  class IndexSecurity implements SecurityTestTrait, NormalUserSecurity {
    @Delegate SecurityServiceTrait s = ConfigReposInternalControllerV4Test.this
    @Delegate ControllerTrait<ConfigReposInternalControllerV4> c = ConfigReposInternalControllerV4Test.this

    @Override
    String getControllerMethodUnderTest() {
      return "listRepos"
    }

    @Override
    void makeHttpCall() {
      getWithApiHeader(controller.controllerBasePath(), [:])
    }
  }

  @Nested
  class Index {

    @BeforeEach
    void setup() {
      loginAsUser()
    }

    @Test
    void 'should list only those existing config repos, with associated parse results, for which the user has permission'() {
      Modification modification = new Modification()
      //noinspection GrDeprecatedAPIUsage
      modification.setRevision("abc")

      PartialConfig partialConfig = new PartialConfig()
      PartialConfigParseResult result = PartialConfigParseResult.parseSuccess(modification, partialConfig)

      ConfigReposConfig repos = new ConfigReposConfig(repo(ID_1), repo(ID_2), repo("test-id"))
      when(service.getConfigRepos()).thenReturn(repos)
      when(dataSource.getLastParseResult(repos.get(0).getRepo())).thenReturn(null)
      when(dataSource.getLastParseResult(repos.get(1).getRepo())).thenReturn(result)

      getWithApiHeader(controller.controllerBasePath())

      assertThatResponse()
        .isOk()
        .hasJsonBody([
          _links         : [
            self: [href: "http://test.host/go$Routes.ConfigRepos.BASE".toString()]
          ],
          _embedded      : [
            config_repos: [
              expectedRepoJson(ID_1, null, null, false),
              expectedRepoJson(ID_2, "abc", null, false)
            ]
          ],
          auto_completion: [
            [key: "pipeline", value: []],
            [key: "environment", value: []],
            [key: "pipeline_group", value: []]
          ]
        ])
    }

    @Test
    void 'should return empty list if the user does not have permission to view any config repos'() {
      ConfigReposConfig repos = new ConfigReposConfig(repo("test-id"), repo("another-id"))
      when(service.getConfigRepos()).thenReturn(repos)

      getWithApiHeader(controller.controllerBasePath())

      def expectedJson = [
        _links         : [
          self: [href: "http://test.host/go$Routes.ConfigRepos.BASE".toString()]
        ],
        _embedded      : [
          config_repos: []
        ],
        auto_completion: [
          [key: "pipeline", value: []],
          [key: "environment", value: []],
          [key: "pipeline_group", value: []]
        ]
      ]
      assertThatResponse()
        .isOk()
        .hasEtag('"e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"')
        .hasJsonBody(expectedJson)
    }

    @Test
    void 'should render 304 when nothing has changed since the client last fetched'() {
      when(service.getConfigRepos()).thenReturn(new ConfigReposConfig(repo(ID_1)))

      getWithApiHeader(controller.controllerBasePath())
      def etag = response.getHeader('ETag')

      getWithApiHeader(controller.controllerBasePath(), ['if-none-match': etag])

      assertThatResponse()
        .hasStatus(304)
        .hasEtag(etag)
        .hasNoBody()
    }

    @Test
    void 'should render the list again when only the material update in-progress state has changed'() {
      when(service.getConfigRepos()).thenReturn(new ConfigReposConfig(repo(ID_1)))
      when(materialUpdateService.isInProgress(any())).thenReturn(true)

      getWithApiHeader(controller.controllerBasePath())
      def etag = response.getHeader('ETag')

      when(materialUpdateService.isInProgress(any())).thenReturn(false)
      getWithApiHeader(controller.controllerBasePath(), ['if-none-match': etag])

      assertThatResponse()
        .isOk()
        .hasJsonBody([
          _links         : [
            self: [href: "http://test.host/go$Routes.ConfigRepos.BASE".toString()]
          ],
          _embedded      : [
            config_repos: [expectedRepoJson(ID_1, null, null, false)]
          ],
          auto_completion: [
            [key: "pipeline", value: []],
            [key: "environment", value: []],
            [key: "pipeline_group", value: []]
          ]
        ])
    }

    @Test
    void 'should set autocompletion values'() {
      ConfigReposConfig repos = new ConfigReposConfig(repo("test-id"), repo("another-id"))

      when(service.getConfigRepos()).thenReturn(repos)
      when(environmentConfigService.getEnvironmentNames()).thenReturn(List.of("env1", "env2"))
      when(pipelineConfigsService.getGroupsForUser(anyString())).thenReturn(List.of(new BasicPipelineConfigs("grp1", new Authorization(), PipelineConfigMother.pipelineConfig("pipeline"))))

      getWithApiHeader(controller.controllerBasePath())

      def expectedJson = [
        _links         : [
          self: [href: "http://test.host/go$Routes.ConfigRepos.BASE".toString()]
        ],
        _embedded      : [
          config_repos: []
        ],
        auto_completion: [
          [
            key  : "pipeline",
            value: ["pipeline"]
          ],
          [
            key  : "environment",
            value: ["env1", "env2"]
          ],
          [
            key  : "pipeline_group",
            value: ["grp1"]
          ]
        ]
      ]

      assertThatResponse()
        .isOk()
        .hasJsonBody(expectedJson)
    }
  }

  @Nested
  class AsUserWithMixedPermissions {
    @BeforeEach
    void setUp() {
      loginAsUser()
      def policy = new Policy(new Allow("administer", "config_repo", "editable"), new Allow("view", "config_repo", "*"))
      when(goConfigService.rolesForUser(any(CaseInsensitiveString))).thenReturn([new RoleConfig(cis("role"), new Users(), policy)])

      def repos = ["editable", "viewable"].collect { id ->
        def config = repo(id)
        config.repo.setPassword("secret-of-$id")
        config.addConfigurations([create("password", true, "secret-of-$id")])
        config
      }
      when(service.getConfigRepos()).thenReturn(new ConfigReposConfig(*repos))
    }

    @Test
    void 'should only include encrypted values in list for config repos which user can administer'() {
      getWithApiHeader(controller.controllerBasePath())

      assertThatResponse().isOk()
      assertThatJson(response.contentAsString).node("_embedded.config_repos[0].configuration")
        .isEqualTo([[key: "password", secure: true, encrypted_value: encrypted("editable")]])
      assertThatJson(response.contentAsString).node("_embedded.config_repos[1].configuration")
        .isEqualTo([[key: "password", secure: true]])
      assertThatJson(response.contentAsString).node("_embedded.config_repos[0].material.attributes.encrypted_password").isEqualTo(encrypted("editable"))
      assertThatJson(response.contentAsString).node("_embedded.config_repos[1].material.attributes.encrypted_password").isAbsent()
    }

    @Test
    void 'should have a different etag for list when user can only view some config repos'() {
      getWithApiHeader(controller.controllerBasePath())
      def etag = response.getHeader("ETag")

      loginAsAdmin()
      getWithApiHeader(controller.controllerBasePath())
      assertThat(response.getHeader("ETag")).isNotNull().isNotEqualTo(etag)
    }

    private static String encrypted(String id) {
      new GoCipher().encrypt("secret-of-$id")
    }
  }

  static Map expectedRepoJson(String id, String revision, String error, boolean isInProgress) {
    return [
      _links                     : [
        self: [href: "http://test.host/go${Routes.ConfigRepos.id(id)}".toString()],
        doc : [href: Routes.ConfigRepos.DOC],
        find: [href: "http://test.host/go${Routes.ConfigRepos.find()}".toString()],
      ],

      id                         : id,
      plugin_id                  : TEST_PLUGIN_ID,
      material                   : [
        type      : "hg",
        attributes: [
          name       : null,
          url        : "${TEST_REPO_URL}/$id".toString(),
          auto_update: true
        ]
      ],
      configuration              : [],
      rules                      : [],
      material_update_in_progress: isInProgress,
      parse_info                 : null == revision ? [:] : [
        error                     : error,
        good_modification         : [
          "username"     : null,
          "email_address": null,
          "revision"     : revision,
          "comment"      : null,
          "modified_time": null
        ],
        latest_parsed_modification: [
          "username"     : null,
          "email_address": null,
          "revision"     : revision,
          "comment"      : null,
          "modified_time": null
        ]
      ]
    ]
  }


  @Nested
  class CheckConnection {
    @BeforeEach
    void setUp() {
      loginAsAdmin()
    }

    @Test
    void 'should render error if material type is invalid'() {
      postWithApiHeader(controller.controllerPath(ID_1, 'material_test'), ["type": "some-random-type"])
      assertThatResponse()
        .isUnprocessableEntity()
        .hasJsonMessage("Your request could not be processed. Invalid material type 'some-random-type'. It has to be one of [git, hg, svn, p4, tfs, dependency, package, plugin].")
    }

    @Test
    void 'should render error if material type does not support check connection functionality'() {
      postWithApiHeader(controller.controllerPath(ID_1, 'material_test'), ["type": "dependency"])
      assertThatResponse()
        .isUnprocessableEntity()
        .hasJsonMessage("Your request could not be processed. The material of type 'dependency' does not support connection testing.")
    }

    @Test
    void 'should render error if material is not valid'() {
      postWithApiHeader(controller.controllerPath(ID_1, 'material_test'), [
        "type"      : "git",
        "attributes": [
          "url"               : "",
          "encrypted_password": "encrypted-password",
          "password"          : "password"
        ]
      ])

      def expectedJSON = [
        "message": "There was an error with the material configuration.\n- url: URL cannot be blank",
        "data"   : [
          "errors"    : [
            "url": ["URL cannot be blank"]
          ],
          "type"      : "git",
          "attributes": [
            "url"             : "",
            "destination"     : null,
            "filter"          : null,
            "invert_filter"   : false,
            "name"            : null,
            "auto_update"     : true,
            "branch"          : "master",
            "shallow_clone"   : false
          ]
        ]
      ]

      assertThatResponse()
        .isUnprocessableEntity()
        .hasJsonMessage("There was an error with the material configuration.\\n- url: URL cannot be blank")
        .hasJsonBody(expectedJSON)
    }

    @Test
    void 'should render error if cannot connect to material'() {
      def material = mock(GitMaterial.class)
      def validationBean = ValidationBean.notValid("some-error")
      when(material.checkConnection(any())).thenReturn(validationBean)
      when(materialConfigConverter.toMaterial(any(MaterialConfig.class))).thenReturn(material)

      postWithApiHeader(controller.controllerPath(ID_1, 'material_test'), [
        "type"      : "git",
        "attributes": [
          "url": "some-url"
        ]
      ])

      assertThatResponse()
        .isUnprocessableEntity()
        .hasJsonMessage("some-error")
    }

    @Test
    void 'should render success response if can connect to material'() {
      def material = mock(GitMaterial.class)
      def validationBean = ValidationBean.valid()
      when(material.checkConnection(any())).thenReturn(validationBean)
      when(materialConfigConverter.toMaterial(any(MaterialConfig.class))).thenReturn(material)

      postWithApiHeader(controller.controllerPath(ID_1, 'material_test'), [
        "type"      : "git",
        "attributes": [
          "url": "some-url"
        ]
      ])

      assertThatResponse()
        .isOk()
        .hasJsonMessage("Connection OK.")

      def mockOrders = inOrder(secretParamResolver, material)
      mockOrders.verify(secretParamResolver).resolveForConfigRepo(eq(material), eq(ID_1))
      mockOrders.verify(material).checkConnection(any())
    }
  }

  static ConfigRepoConfig repo(String id) {
    HgMaterialConfig materialConfig = hg("${TEST_REPO_URL}/$id", "")
    ConfigRepoConfig repo = ConfigRepoConfig.createConfigRepoConfig(materialConfig, TEST_PLUGIN_ID, id)

    return repo
  }

}
