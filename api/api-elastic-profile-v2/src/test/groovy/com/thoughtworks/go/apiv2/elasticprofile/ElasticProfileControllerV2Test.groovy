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
package com.thoughtworks.go.apiv2.elasticprofile

import com.thoughtworks.go.api.SecurityTestTrait
import com.thoughtworks.go.api.spring.ApiAuthorizationHelper
import com.thoughtworks.go.apiv2.elasticprofile.representers.ElasticProfileRepresenter
import com.thoughtworks.go.apiv2.elasticprofile.representers.ElasticProfilesRepresenter
import com.thoughtworks.go.config.CaseInsensitiveString
import com.thoughtworks.go.config.RoleConfig
import com.thoughtworks.go.config.Users
import com.thoughtworks.go.config.elastic.ClusterProfile
import com.thoughtworks.go.config.elastic.ElasticProfile
import com.thoughtworks.go.config.elastic.ElasticProfiles
import com.thoughtworks.go.config.policy.Allow
import com.thoughtworks.go.config.policy.Policy
import com.thoughtworks.go.i18n.LocalizedMessage
import com.thoughtworks.go.security.GoCipher
import com.thoughtworks.go.server.domain.Username
import com.thoughtworks.go.server.service.ClusterProfilesService
import com.thoughtworks.go.server.service.ElasticProfileService
import com.thoughtworks.go.server.service.EntityHashingService
import com.thoughtworks.go.server.service.result.HttpLocalizedOperationResult
import com.thoughtworks.go.spark.AdminUserSecurity
import com.thoughtworks.go.spark.ControllerTrait
import com.thoughtworks.go.spark.NormalUserSecurity
import com.thoughtworks.go.spark.SecurityServiceTrait
import groovy.json.JsonBuilder
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.Mock
import org.mockito.invocation.InvocationOnMock
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.quality.Strictness

import static com.thoughtworks.go.api.util.HaltApiMessages.etagDoesNotMatch
import static com.thoughtworks.go.api.util.HaltApiMessages.renameOfEntityIsNotSupportedMessage
import static com.thoughtworks.go.config.CaseInsensitiveString.cis
import static com.thoughtworks.go.domain.packagerepository.ConfigurationPropertyMother.create
import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson
import static org.assertj.core.api.Assertions.assertThat
import static org.mockito.ArgumentMatchers.any
import static org.mockito.ArgumentMatchers.eq
import static org.mockito.Mockito.doAnswer
import static org.mockito.Mockito.never
import static org.mockito.Mockito.verify
import static org.mockito.Mockito.when

@MockitoSettings(strictness = Strictness.LENIENT)
class ElasticProfileControllerV2Test implements SecurityServiceTrait, ControllerTrait<ElasticProfileControllerV2> {
  @Mock
  private ElasticProfileService elasticProfileService

  @Mock
  private EntityHashingService entityHashingService

  @Mock
  private ClusterProfilesService clusterProfileService

  @Override
  ElasticProfileControllerV2 createControllerInstance() {
    return new ElasticProfileControllerV2(elasticProfileService, new ApiAuthorizationHelper(securityService, goConfigService), entityHashingService, clusterProfileService)
  }

  @Nested
  class Index {

    @Nested
    class Security implements SecurityTestTrait, NormalUserSecurity {
      @Delegate SecurityServiceTrait s = ElasticProfileControllerV2Test.this
      @Delegate ControllerTrait<ElasticProfileControllerV2> c = ElasticProfileControllerV2Test.this

      @Override
      String getControllerMethodUnderTest() {
        return 'index'
      }

      @Override
      void makeHttpCall() {
        getWithApiHeader(controller.controllerPath())
      }
    }

    @Nested
    class AsAdmin {
      @BeforeEach
      void setUp() {
        loginAsAdmin()
      }

      @Test
      void 'should list all elastic profiles'() {
        def elasticProfiles = new ElasticProfiles(
          new ElasticProfile("docker", "prod-cluster", create("docker-uri", false, "unix:///var/run/docker")),
          new ElasticProfile("ecs", "prod-cluster", create("ACCESS_KEY", true, "encrypted-key")),
          new ElasticProfile("k8s", "prod-cluster", create("cluster-uri", false, "https://foo.bar"))
        )

        when(elasticProfileService.getPluginProfiles()).thenReturn(elasticProfiles)

        getWithApiHeader(controller.controllerPath())

        assertThatResponse()
          .isOk()
          .hasContentType(controller.mimeType)
          .hasBodyWithJsonObject(ElasticProfilesRepresenter, elasticProfiles)
      }
    }
  }

  @Nested
  class Show {
    @BeforeEach
    void setUp() {
      when(elasticProfileService.findProfile('docker')).thenReturn(new ElasticProfile("docker", "prod-cluster"))
    }

    @Nested
    class Security implements SecurityTestTrait, AdminUserSecurity {
      @Delegate SecurityServiceTrait s = ElasticProfileControllerV2Test.this
      @Delegate ControllerTrait<ElasticProfileControllerV2> c = ElasticProfileControllerV2Test.this

      @Override
      String getControllerMethodUnderTest() {
        return 'show'
      }

      @Override
      void makeHttpCall() {
        getWithApiHeader(controller.controllerPath("/docker"))
      }
    }

    @Nested
    class AsAdmin {
      @BeforeEach
      void setUp() {
        loginAsAdmin()
      }

      @Test
      void 'should return elastic profile of specified id'() {
        def dockerElasticProfile = new ElasticProfile("docker", "prod-cluster", create("docker-uri", false, "unix:///var/run/docker"))

        when(entityHashingService.hashForEntity(dockerElasticProfile)).thenReturn('digest')
        when(elasticProfileService.findProfile('docker')).thenReturn(dockerElasticProfile)

        getWithApiHeader(controller.controllerPath('/docker'))

        assertThatResponse()
          .isOk()
          .hasEtag('"digest"')
          .hasContentType(controller.mimeType)
          .hasBodyWithJsonObject(ElasticProfileRepresenter, dockerElasticProfile)
      }

      @Test
      void 'should return 404 if elastic profile with id does not exist'() {
        when(elasticProfileService.findProfile('docker')).thenReturn(null)

        getWithApiHeader(controller.controllerPath('/docker'))

        assertThatResponse()
          .isNotFound()
          .hasJsonMessage(controller.entityType.notFoundMessage("docker"))
          .hasContentType(controller.mimeType)
      }

      @Test
      void 'should return 304 if elastic profile is not modified'() {
        def dockerElasticProfile = new ElasticProfile("docker", "prod-cluster", create("docker-uri", false, "unix:///var/run/docker"))

        when(entityHashingService.hashForEntity(dockerElasticProfile)).thenReturn('digest')
        when(elasticProfileService.findProfile('docker')).thenReturn(dockerElasticProfile)

        getWithApiHeader(controller.controllerPath('/docker'), ['if-none-match': '"digest"'])

        assertThatResponse()
          .isNotModified()
          .hasContentType(controller.mimeType)
      }

      @Test
      void 'should return 200 with elastic profile if etag does not match'() {
        def dockerElasticProfile = new ElasticProfile("docker", "prod-cluster", create("docker-uri", false, "unix:///var/run/docker"))

        when(entityHashingService.hashForEntity(dockerElasticProfile)).thenReturn('digest-new')
        when(elasticProfileService.findProfile('docker')).thenReturn(dockerElasticProfile)

        getWithApiHeader(controller.controllerPath('/docker'), ['if-none-match': '"digest"'])

        assertThatResponse()
          .isOk()
          .hasEtag('"digest-new"')
          .hasContentType(controller.mimeType)
          .hasBodyWithJsonObject(ElasticProfileRepresenter, dockerElasticProfile)
      }
    }
  }

  @Nested
  class AsUserWithMixedPermissions {
    @BeforeEach
    void setUp() {
      loginAsUser()
      def policy = new Policy(new Allow("administer", "elastic_agent_profile", "editable"), new Allow("view", "elastic_agent_profile", "*"))
      when(goConfigService.rolesForUser(any(CaseInsensitiveString))).thenReturn([new RoleConfig(cis("role"), new Users(), policy)])

      def profiles = ["editable", "viewable"].collect { new ElasticProfile(it, "prod-cluster", create("password", true, "secret-of-$it")) }
      when(elasticProfileService.getPluginProfiles()).thenReturn(new ElasticProfiles(*profiles))
      profiles.each { when(elasticProfileService.findProfile(it.id)).thenReturn(it) }
      when(entityHashingService.hashForEntity(any(ElasticProfile) as ElasticProfile)).thenReturn("digest")
    }

    @Test
    void 'should only include encrypted values in list for profiles which user can administer'() {
      getWithApiHeader(controller.controllerPath())

      assertThatResponse().isOk()
      assertThatJson(response.contentAsString).node("_embedded.profiles[0].properties")
        .isEqualTo([[key: "password", secure: true, encrypted_value: encrypted("editable")]])
      assertThatJson(response.contentAsString).node("_embedded.profiles[1].properties")
        .isEqualTo([[key: "password", secure: true]])
    }

    @Test
    void 'should include encrypted values when user can administer'() {
      getWithApiHeader(controller.controllerPath("/editable"))

      assertThatResponse().isOk().hasEtag('"digest"')
      assertThatJson(response.contentAsString).node("properties").isEqualTo([[key: "password", secure: true, encrypted_value: encrypted("editable")]])
    }

    @Test
    void 'should hide encrypted values with a different etag when user can only view'() {
      getWithApiHeader(controller.controllerPath("/viewable"))

      assertThatResponse().isOk()
      assertThatJson(response.contentAsString).node("properties").isEqualTo([[key: "password", secure: true]])
      assertThat(response.getHeader("ETag")).isNotNull().isNotEqualTo('"digest"')
    }

    private static String encrypted(String id) {
      new GoCipher().encrypt("secret-of-$id")
    }
  }

  @Nested
  class Create {

    @Nested
    class Security implements SecurityTestTrait, AdminUserSecurity {
      @Delegate SecurityServiceTrait s = ElasticProfileControllerV2Test.this
      @Delegate ControllerTrait<ElasticProfileControllerV2> c = ElasticProfileControllerV2Test.this

      @Override
      String getControllerMethodUnderTest() {
        return "create"
      }

      @Override
      void makeHttpCall() {
        postWithApiHeader(controller.controllerPath(), [id: 'some-id', 'cluster_profile_id': 'clusteer-id'])
      }
    }

    @Nested
    class AsAdmin {
      @BeforeEach
      void setUp() {
        loginAsAdmin()
      }

      @Test
      void 'should create elastic profile from given json payload'() {
        def jsonPayload = [
          id                : 'docker',
          cluster_profile_id: "prod-cluster",
          properties        : [
            [
              "key"  : "DockerURI",
              "value": "http://foo"
            ]
          ]]

        when(clusterProfileService.findProfile("prod-cluster")).thenReturn(new ClusterProfile("prod-cluster", "cd.go.docker"))
        when(entityHashingService.hashForEntity(any() as ElasticProfile)).thenReturn('some-digest')

        postWithApiHeader(controller.controllerPath(), jsonPayload)

        assertThatResponse()
          .isOk()
          .hasEtag('"some-digest"')
          .hasContentType(controller.mimeType)
          .hasBodyWithJsonObject(ElasticProfileRepresenter, new ElasticProfile("docker", "prod-cluster", create("DockerURI", false, "http://foo")))
      }

      @Test
      void 'should not create elastic profile from given json payload when specified cluster profile does not exists'() {
        def jsonPayload = [
          id                : 'docker',
          cluster_profile_id: "prod-cluster",
          properties        : [
            [
              "key"  : "DockerURI",
              "value": "http://foo"
            ]
          ]]

        when(entityHashingService.hashForEntity(any() as ElasticProfile)).thenReturn('some-digest')

        postWithApiHeader(controller.controllerPath(), jsonPayload)

        assertThatResponse()
          .isUnprocessableEntity()
          .hasJsonMessage("No Cluster Profile exists with the specified cluster_profile_id 'prod-cluster'.")
      }

      @Test
      void 'should not create elastic profile in case of validation error and return the profile with errors'() {
        def jsonPayload = [
          id                : 'docker',
          cluster_profile_id: "prod-cluster",
          properties        : [
            [
              "key"  : "DockerURI",
              "value": "http://foo"
            ]
          ]]

        when(clusterProfileService.findProfile("prod-cluster")).thenReturn(new ClusterProfile("prod-cluster", "cd.go.docker"))
        when(elasticProfileService.create(any(), any() as ElasticProfile, any()))
          .then({ InvocationOnMock invocation ->
          ElasticProfile elasticProfile = invocation.getArgument(1)
          elasticProfile.addError("plugin_id", "Plugin not installed.")
          HttpLocalizedOperationResult result = invocation.getArgument(2)
          result.unprocessableEntity("validation failed")
        })

        postWithApiHeader(controller.controllerPath(), jsonPayload)

        def expectedResponseBody = [
          message: "validation failed",
          data   : [
            id                : "docker",
            cluster_profile_id: "prod-cluster",
            properties        : [[key: "DockerURI", value: "http://foo"]],
            errors            : [plugin_id: ["Plugin not installed."]]
          ]
        ]

        assertThatResponse()
          .isUnprocessableEntity()
          .hasContentType(controller.mimeType)
          .hasJsonBody(new JsonBuilder(expectedResponseBody).toString())
      }

      @Test
      void 'should not create elastic profile if one already exist with same id'() {
        def existingElasticProfile = new ElasticProfile("docker", 'foo', create("DockerURI", false, "http://foo"))
        def jsonPayload = [
          id                : 'docker',
          cluster_profile_id: "prod-cluster",
          properties        : [
            [
              "key"  : "DockerURI",
              "value": "http://foo"
            ]
          ]]

        when(entityHashingService.hashForEntity(any() as ElasticProfile)).thenReturn('some-digest')
        when(elasticProfileService.findProfile("docker")).thenReturn(existingElasticProfile)

        postWithApiHeader(controller.controllerPath(), jsonPayload)

        def expectedResponseBody = [
          message: "Failed to add elasticProfile 'docker'. Another elasticProfile with the same name already exists.",
          data   : [
            id                : "docker",
            cluster_profile_id: "prod-cluster",
            properties        : [[key: "DockerURI", value: "http://foo"]],
            errors            : [id: ["Elastic profile ids should be unique. Elastic profile with id 'docker' already exists."]]
          ]
        ]

        assertThatResponse()
          .isUnprocessableEntity()
          .hasContentType(controller.mimeType)
          .hasJsonBody(new JsonBuilder(expectedResponseBody).toString())
      }
    }
  }

  @Nested
  class Update {
    @BeforeEach
    void setUp() {
      when(elasticProfileService.findProfile('docker')).thenReturn(new ElasticProfile("docker", "prod-cluster"))
    }

    @Nested
    class Security implements SecurityTestTrait, AdminUserSecurity {
      @Delegate SecurityServiceTrait s = ElasticProfileControllerV2Test.this
      @Delegate ControllerTrait<ElasticProfileControllerV2> c = ElasticProfileControllerV2Test.this

      @Override
      String getControllerMethodUnderTest() {
        return "update"
      }

      @Override
      void makeHttpCall() {
        putWithApiHeader(controller.controllerPath("/docker"), '{}')
      }
    }

    @Nested
    class AsAdmin {
      @BeforeEach
      void setUp() {
        loginAsAdmin()
      }

      @Test
      void 'should update elastic profile if etag matches'() {
        def existingProfile = new ElasticProfile("docker", "prod-cluster", create("DockerURI", false, "http://foo"))
        def updatedProfile = new ElasticProfile("docker", "prod-cluster", create("DockerURI", false, "http://new-uri"))
        def jsonPayload = [
          id                : 'docker',
          cluster_profile_id: "prod-cluster",
          properties        : [
            [
              "key"  : "DockerURI",
              "value": "http://new-uri"
            ]
          ]]

        when(clusterProfileService.findProfile("prod-cluster")).thenReturn(new ClusterProfile("prod-cluster", "cd.go.docker"))
        when(entityHashingService.hashForEntity(existingProfile)).thenReturn('some-digest')
        when(entityHashingService.hashForEntity(updatedProfile)).thenReturn('new-digest')
        when(elasticProfileService.findProfile("docker")).thenReturn(existingProfile)

        putWithApiHeader(controller.controllerPath("/docker"), ['if-match': 'some-digest'], jsonPayload)

        assertThatResponse()
          .isOk()
          .hasEtag('"new-digest"')
          .hasContentType(controller.mimeType)
          .hasBodyWithJsonObject(ElasticProfileRepresenter, updatedProfile)
      }

      @Test
      void 'should not update elastic profile when specified cluster profile does not exists'() {
        def existingProfile = new ElasticProfile("docker", "prod-cluster", create("DockerURI", false, "http://foo"))
        def updatedProfile = new ElasticProfile("docker", "prod-cluster", create("DockerURI", false, "http://new-uri"))
        def jsonPayload = [
          id                : 'docker',
          cluster_profile_id: "prod-cluster",
          properties        : [
            [
              "key"  : "DockerURI",
              "value": "http://new-uri"
            ]
          ]]

        when(entityHashingService.hashForEntity(existingProfile)).thenReturn('some-digest')
        when(entityHashingService.hashForEntity(updatedProfile)).thenReturn('new-digest')
        when(elasticProfileService.findProfile("docker")).thenReturn(existingProfile)

        putWithApiHeader(controller.controllerPath("/docker"), ['if-match': 'some-digest'], jsonPayload)

        assertThatResponse()
          .isUnprocessableEntity()
          .hasJsonMessage("No Cluster Profile exists with the specified cluster_profile_id 'prod-cluster'.")
      }

      @Test
      void 'should not update elastic profile if etag does not match'() {
        def existingProfile = new ElasticProfile("docker", "prod-cluster", create("DockerURI", false, "http://foo"))
        def jsonPayload = [
          id                : 'docker',
          cluster_profile_id: "prod-cluster",
          properties        : [
            [
              "key"  : "DockerURI",
              "value": "http://new-uri"
            ]
          ]]

        when(entityHashingService.hashForEntity(existingProfile)).thenReturn('some-digest')
        when(elasticProfileService.findProfile("docker")).thenReturn(existingProfile)

        putWithApiHeader(controller.controllerPath("/docker"), ['if-match': 'wrong-digest'], jsonPayload)

        assertThatResponse()
          .isPreconditionFailed()
          .hasContentType(controller.mimeType)
          .hasJsonMessage(etagDoesNotMatch("elasticProfile", "docker"))
      }

      @Test
      void 'should return 404 if the profile does not exists'() {
        when(elasticProfileService.findProfile("docker")).thenReturn(null)
        putWithApiHeader(controller.controllerPath("/docker"), ['if-match': 'wrong-digest'], [:])

        assertThatResponse()
          .isNotFound()
          .hasContentType(controller.mimeType)
          .hasJsonMessage(controller.entityType.notFoundMessage("docker"))
      }

      @Test
      void 'should return 422 if attempted rename'() {
        def existingProfile = new ElasticProfile("docker", "prod-cluster", create("DockerURI", false, "http://foo"))
        def jsonPayload = [
          id                : 'docker-new',
          cluster_profile_id: "prod-cluster",
          properties        : [
            [
              "key"  : "DockerURI",
              "value": "http://new-uri"
            ]
          ]]

        when(entityHashingService.hashForEntity(existingProfile)).thenReturn('some-digest')
        when(elasticProfileService.findProfile("docker")).thenReturn(existingProfile)

        putWithApiHeader(controller.controllerPath("/docker"), ['if-match': 'some-digest'], jsonPayload)

        assertThatResponse()
          .isUnprocessableEntity()
          .hasContentType(controller.mimeType)
          .hasJsonMessage(renameOfEntityIsNotSupportedMessage('elasticProfile'))
      }

      @Test
      void 'should return 422 for validation error'() {
        def existingProfile = new ElasticProfile("docker", "prod-cluster", create("DockerURI", false, "http://foo"))
        def jsonPayload = [
          id                : 'docker',
          cluster_profile_id: "prod-cluster",
          properties        : [
            [
              "key"  : "DockerURI",
              "value": "http://foo"
            ]
          ]]

        when(clusterProfileService.findProfile("prod-cluster")).thenReturn(new ClusterProfile("prod-cluster", "cd.go.docker"))
        when(entityHashingService.hashForEntity(existingProfile)).thenReturn('some-digest')
        when(elasticProfileService.findProfile("docker")).thenReturn(existingProfile)

        when(elasticProfileService.update(any(), any() as String, any() as ElasticProfile, any()))
          .then({ InvocationOnMock invocation ->
          ElasticProfile elasticProfile = invocation.getArgument(2)
          elasticProfile.addError("plugin_id", "Plugin not installed.")
          HttpLocalizedOperationResult result = invocation.getArgument(3)
          result.unprocessableEntity("validation failed")
        })

        putWithApiHeader(controller.controllerPath("/docker"), ['if-match': 'some-digest'], jsonPayload)

        def expectedResponseBody = [
          message: "validation failed",
          data   : [
            id                : "docker",
            cluster_profile_id: "prod-cluster",
            properties        : [[key: "DockerURI", value: "http://foo"]],
            errors            : [plugin_id: ["Plugin not installed."]]
          ]
        ]

        assertThatResponse()
          .isUnprocessableEntity()
          .hasContentType(controller.mimeType)
          .hasJsonBody(new JsonBuilder(expectedResponseBody).toString())
      }
    }

    @Nested
    class AsClusterAdmin {
      @BeforeEach
      void setUp() {
        loginAsUser()
        Policy policy = new Policy()
        policy.add(new Allow("administer", "cluster_profile", "prod-cluster"))
        when(goConfigService.rolesForUser(any(CaseInsensitiveString.class))).thenReturn([new RoleConfig(new CaseInsensitiveString("prod-admins"), new Users(), policy)])

        def existingProfile = new ElasticProfile("docker", "prod-cluster")
        when(elasticProfileService.findProfile("docker")).thenReturn(existingProfile)
        when(entityHashingService.hashForEntity(existingProfile)).thenReturn('some-digest')
        when(clusterProfileService.findProfile("prod-cluster")).thenReturn(new ClusterProfile("prod-cluster", "cd.go.docker"))
        when(clusterProfileService.findProfile("other-cluster")).thenReturn(new ClusterProfile("other-cluster", "cd.go.docker"))
      }

      @Test
      void 'should update elastic profile within an administered cluster'() {
        putWithApiHeader(controller.controllerPath("/docker"), ['if-match': 'some-digest'], [id: 'docker', cluster_profile_id: 'prod-cluster'])

        assertThatResponse().isOk()
        verify(elasticProfileService).update(any(), eq('some-digest'), any(), any())
      }

      @Test
      void 'should not move elastic profile to a cluster which is not administered'() {
        putWithApiHeader(controller.controllerPath("/docker"), ['if-match': 'some-digest'], [id: 'docker', cluster_profile_id: 'other-cluster'])

        assertThatResponse().isForbidden()
        verify(elasticProfileService, never()).update(any(), any(), any(), any())
      }
    }
  }

  @Nested
  class Destroy {
    @BeforeEach
    void setUp() {
      when(elasticProfileService.findProfile('docker')).thenReturn(new ElasticProfile("docker", "prod-cluster"))
    }

    @Nested
    class Security implements SecurityTestTrait, AdminUserSecurity {
      @Delegate SecurityServiceTrait s = ElasticProfileControllerV2Test.this
      @Delegate ControllerTrait<ElasticProfileControllerV2> c = ElasticProfileControllerV2Test.this

      @Override
      String getControllerMethodUnderTest() {
        return "destroy"
      }

      @Override
      void makeHttpCall() {
        deleteWithApiHeader(controller.controllerPath("/docker"), [id: 'some-id'])
      }
    }

    @Nested
    class AsAdmin {
      @BeforeEach
      void setUp() {
        loginAsAdmin()
      }

      @Test
      void 'should delete elastic profile with given id'() {
        def elasticProfile = new ElasticProfile("docker", "prod-cluster", create("DockerURI", false, "http://foo"))

        when(elasticProfileService.findProfile("docker")).thenReturn(elasticProfile)
        when(elasticProfileService.delete(any(), any() as ElasticProfile, any())).then({ InvocationOnMock invocation ->
          HttpLocalizedOperationResult result = invocation.getArgument(2)
          result.setMessage(LocalizedMessage.resourceDeleteSuccessful('elastic profile', elasticProfile.getId()))
        })

        deleteWithApiHeader(controller.controllerPath('/docker'))

        assertThatResponse()
          .isOk()
          .hasContentType(controller.mimeType)
          .hasJsonMessage(LocalizedMessage.resourceDeleteSuccessful('elastic profile', elasticProfile.getId()))
      }

      @Test
      void 'should return 404 if elastic profile with id does not exist'() {
        when(elasticProfileService.findProfile("docker")).thenReturn(null)

        deleteWithApiHeader(controller.controllerPath('/docker'))

        assertThatResponse()
          .isNotFound()
          .hasContentType(controller.mimeType)
          .hasJsonMessage(controller.entityType.notFoundMessage("docker"))
      }

      @Test
      void 'should return validation error on failure'() {
        def elasticProfile = new ElasticProfile("docker", "prod-cluster", create("DockerURI", false, "http://foo"))

        when(elasticProfileService.findProfile('docker')).thenReturn(elasticProfile)
        doAnswer({ InvocationOnMock invocation ->
          ((HttpLocalizedOperationResult) invocation.getArgument(2)).unprocessableEntity("save failed")
        }).when(elasticProfileService).delete(any() as Username, eq(elasticProfile), any())

        deleteWithApiHeader(controller.controllerPath('/docker'))

        assertThatResponse()
          .isUnprocessableEntity()
          .hasContentType(controller.mimeType)
          .hasJsonMessage('save failed')
      }
    }
  }
}
