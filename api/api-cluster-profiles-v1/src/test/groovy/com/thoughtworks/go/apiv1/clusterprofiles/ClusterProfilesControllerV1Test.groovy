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
package com.thoughtworks.go.apiv1.clusterprofiles

import com.thoughtworks.go.api.SecurityTestTrait
import com.thoughtworks.go.api.spring.ApiAuthorizationHelper
import com.thoughtworks.go.apiv1.clusterprofiles.representers.ClusterProfileRepresenter
import com.thoughtworks.go.apiv1.clusterprofiles.representers.ClusterProfilesRepresenter
import com.thoughtworks.go.config.CaseInsensitiveString
import com.thoughtworks.go.config.RoleConfig
import com.thoughtworks.go.config.Users
import com.thoughtworks.go.config.elastic.ClusterProfile
import com.thoughtworks.go.config.elastic.ClusterProfiles
import com.thoughtworks.go.config.policy.Allow
import com.thoughtworks.go.config.policy.Policy
import com.thoughtworks.go.security.GoCipher
import com.thoughtworks.go.server.domain.Username
import com.thoughtworks.go.server.service.ClusterProfilesService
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
import static org.mockito.Mockito.when

@MockitoSettings(strictness = Strictness.LENIENT)
class ClusterProfilesControllerV1Test implements SecurityServiceTrait, ControllerTrait<ClusterProfilesControllerV1> {
  @Mock
  ClusterProfilesService clusterProfilesService

  @Mock
  EntityHashingService entityHashingService

  @Override
  ClusterProfilesControllerV1 createControllerInstance() {
    new ClusterProfilesControllerV1(new ApiAuthorizationHelper(securityService, goConfigService), clusterProfilesService, entityHashingService)
  }

  @Nested
  class Index {
    @Nested
    class Security implements SecurityTestTrait, NormalUserSecurity {
      @Delegate SecurityServiceTrait s = ClusterProfilesControllerV1Test.this
      @Delegate ControllerTrait<ClusterProfilesControllerV1> c = ClusterProfilesControllerV1Test.this

      @Override
      String getControllerMethodUnderTest() {
        return "index"
      }

      @Override
      void makeHttpCall() {
        getWithApiHeader(controller.controllerBasePath())
      }
    }

    @Nested
    class AsAdminUser {
      def clusterProfile

      @BeforeEach
      void setUp() {
        loginAsAdmin()

        clusterProfile = new ClusterProfile("docker", "cd.go.docker")

        when(clusterProfilesService.getPluginProfiles()).thenReturn(new ClusterProfiles(clusterProfile))
      }

      @Test
      void 'should render all clusters'() {
        getWithApiHeader(controller.controllerBasePath())

        assertThatResponse()
          .isOk()
          .hasContentType(controller.mimeType)
          .hasBodyWithJsonObject(ClusterProfilesRepresenter.class, new ClusterProfiles(clusterProfile))
      }
    }
  }

  @Nested
  class GetClusterProfile {
    @Nested
    class Security implements SecurityTestTrait, AdminUserSecurity {
      @Delegate SecurityServiceTrait s = ClusterProfilesControllerV1Test.this
      @Delegate ControllerTrait<ClusterProfilesControllerV1> c = ClusterProfilesControllerV1Test.this

      @Override
      String getControllerMethodUnderTest() {
        return "getClusterProfile"
      }

      @Override
      void makeHttpCall() {
        getWithApiHeader(controller.controllerPath("/docker"))
      }
    }

    @Nested
    class AsAdminUser {
      def clusterProfile

      @BeforeEach
      void setUp() {
        loginAsAdmin()

        clusterProfile = new ClusterProfile("docker", "cd.go.docker")

        when(clusterProfilesService.findProfile("docker")).thenReturn(clusterProfile)
        when(entityHashingService.hashForEntity(clusterProfile)).thenReturn("digest")
      }

      @Test
      void 'should render cluster profile'() {
        getWithApiHeader(controller.controllerPath("/docker"))

        assertThatResponse()
          .isOk()
          .hasContentType(controller.mimeType)
          .hasEtag('"digest"')
          .hasBodyWithJsonObject(ClusterProfileRepresenter.class, clusterProfile)
      }

      @Test
      void 'should render not modified when ETag matches'() {
        getWithApiHeader(controller.controllerPath("/docker"), ['if-none-match': 'digest'])

        assertThatResponse()
          .isNotModified()
      }


      @Test
      void 'should render not found exception for non existent cluster profile'() {
        getWithApiHeader(controller.controllerPath("/test"))

        assertThatResponse()
          .isNotFound()
      }

    }
  }

  @Nested
  class AsUserWithMixedPermissions {
    @BeforeEach
    void setUp() {
      loginAsUser()
      def policy = new Policy(new Allow("administer", "cluster_profile", "editable"), new Allow("view", "cluster_profile", "*"))
      when(goConfigService.rolesForUser(any(CaseInsensitiveString))).thenReturn([new RoleConfig(cis("role"), new Users(), policy)])

      def profiles = ["editable", "viewable"].collect { new ClusterProfile(it, "cd.go.docker", create("password", true, "secret-of-$it")) }
      when(clusterProfilesService.getPluginProfiles()).thenReturn(new ClusterProfiles(*profiles))
      profiles.each { when(clusterProfilesService.findProfile(it.id)).thenReturn(it) }
      when(entityHashingService.hashForEntity(any(ClusterProfile) as ClusterProfile)).thenReturn("digest")
    }

    @Test
    void 'should only include encrypted values in list for profiles which user can administer'() {
      getWithApiHeader(controller.controllerBasePath())

      assertThatResponse().isOk()
      assertThatJson(response.contentAsString).node("_embedded.cluster_profiles[0].properties")
        .isEqualTo([[key: "password", secure: true, encrypted_value: encrypted("editable")]])
      assertThatJson(response.contentAsString).node("_embedded.cluster_profiles[1].properties")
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
      @Delegate SecurityServiceTrait s = ClusterProfilesControllerV1Test.this
      @Delegate ControllerTrait<ClusterProfilesControllerV1> c = ClusterProfilesControllerV1Test.this

      @Override
      String getControllerMethodUnderTest() {
        return "create"
      }

      @Override
      void makeHttpCall() {
        postWithApiHeader(controller.controllerPath(), [id: 'some_id'])
      }
    }

    @Nested
    class AsAdminUser {
      def clusterProfile

      @BeforeEach
      void setUp() {
        loginAsAdmin()

        clusterProfile = new ClusterProfile("docker", "cd.go.docker")
        when(entityHashingService.hashForEntity(clusterProfile)).thenReturn("digest")
      }

      @Test
      void 'should create cluster profile'() {
        def jsonPayload = [
          id        : 'docker',
          plugin_id : 'cd.go.docker',
          properties: []]

        postWithApiHeader(controller.controllerPath(), jsonPayload)

        assertThatResponse()
          .isOk()
          .hasEtag('"digest"')
          .hasContentType(controller.mimeType)
          .hasBodyWithJsonObject(ClusterProfileRepresenter, clusterProfile)
      }

      @Test
      void 'should not create cluster profile if one already exist with same id'() {
        def existingClusterProfile = new ClusterProfile("docker", "cd.go.docker", create("DockerURI", false, "http://foo"))

        def jsonPayload = [
          id        : 'docker',
          plugin_id : 'cd.go.docker',
          properties: [
            [
              "key"  : "DockerURI",
              "value": "http://foo"
            ]
          ]]

        when(entityHashingService.hashForEntity(any() as ClusterProfile)).thenReturn('some-digest')
        when(clusterProfilesService.findProfile("docker")).thenReturn(existingClusterProfile)

        postWithApiHeader(controller.controllerPath(), jsonPayload)

        def expectedResponseBody = [
          message: "Failed to add Cluster Profile 'docker'. Another Cluster Profile with the same name already exists.",
          data   : [
            id        : "docker",
            plugin_id : "cd.go.docker",
            properties: [[key: "DockerURI", value: "http://foo"]],
            errors    : [id: ["Cluster Profile ids should be unique. Cluster Profile with id 'docker' already exists."]]
          ]
        ]

        assertThatResponse()
          .isUnprocessableEntity()
          .hasContentType(controller.mimeType)
          .hasJsonBody(new JsonBuilder(expectedResponseBody).toString())
      }

      @Test
      void 'should render errors occurred while creating cluster profile'() {
        def jsonPayload = [
          id        : 'docker',
          plugin_id : 'cd.go.docker',
          properties: []
        ]

        when(clusterProfilesService.create(any() as ClusterProfile, any() as Username, any())).then({ InvocationOnMock invocation ->
          HttpLocalizedOperationResult result = invocation.getArgument(2)
          result.unprocessableEntity("Boom!")
        })

        postWithApiHeader(controller.controllerPath(), jsonPayload)

        assertThatResponse()
          .isUnprocessableEntity()
          .hasJsonMessage("Boom!")
      }
    }
  }

  @Nested
  class DeleteClusterProfile {
    @Nested
    class Security implements SecurityTestTrait, AdminUserSecurity {
      @Delegate SecurityServiceTrait s = ClusterProfilesControllerV1Test.this
      @Delegate ControllerTrait<ClusterProfilesControllerV1> c = ClusterProfilesControllerV1Test.this

      @Override
      String getControllerMethodUnderTest() {
        return "deleteClusterProfile"
      }

      @Override
      void makeHttpCall() {
        deleteWithApiHeader(controller.controllerPath("/docker"))
      }
    }

    @Nested
    class AsAdminUser {
      @BeforeEach
      void setUp() {
        loginAsAdmin()
      }

      @Test
      void 'should delete cluster profile'() {
        def clusterProfile = new ClusterProfile("docker", "cd.go.docker")
        when(clusterProfilesService.findProfile("docker")).thenReturn(clusterProfile)

        deleteWithApiHeader(controller.controllerPath("/docker"))

        assertThatResponse()
          .isOk()
      }

      @Test
      void 'should render not found exception for non existent cluster profile'() {
        when(clusterProfilesService.getPluginProfiles()).thenReturn(new ClusterProfiles())

        deleteWithApiHeader(controller.controllerPath("/docker"))

        assertThatResponse()
          .isNotFound()
      }
    }
  }

  @Nested
  class Update {

    @Nested
    class Security implements SecurityTestTrait, AdminUserSecurity {
      @Delegate SecurityServiceTrait s = ClusterProfilesControllerV1Test.this
      @Delegate ControllerTrait<ClusterProfilesControllerV1> c = ClusterProfilesControllerV1Test.this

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
      void 'should update cluster profile if etag matches'() {
        def existingCluster = new ClusterProfile("docker", "cd.go.docker", create("DockerURI", false, "http://foo"))
        def updatedCluster = new ClusterProfile("docker", "cd.go.docker", create("DockerURI", false, "http://new-uri"))

        def jsonPayload = [
          id        : 'docker',
          plugin_id : 'cd.go.docker',
          properties: [
            [
              "key"  : "DockerURI",
              "value": "http://new-uri"
            ]
          ]]

        when(entityHashingService.hashForEntity(existingCluster)).thenReturn('some-digest')
        when(entityHashingService.hashForEntity(updatedCluster)).thenReturn('new-digest')
        when(clusterProfilesService.findProfile("docker")).thenReturn(existingCluster)

        putWithApiHeader(controller.controllerPath("/docker"), ['if-match': 'some-digest'], jsonPayload)

        assertThatResponse()
          .isOk()
          .hasEtag('"new-digest"')
          .hasContentType(controller.mimeType)
          .hasBodyWithJsonObject(ClusterProfileRepresenter, updatedCluster)
      }

      @Test
      void 'should not update cluster profile if etag does not match'() {
        def existingProfile = new ClusterProfile("docker", "cd.go.docker", create("DockerURI", false, "http://foo"))

        def jsonPayload = [
          id        : 'docker',
          plugin_id : 'cd.go.docker',
          properties: [
            [
              "key"  : "DockerURI",
              "value": "http://new-uri"
            ]
          ]]

        when(entityHashingService.hashForEntity(existingProfile)).thenReturn('some-digest')
        when(clusterProfilesService.findProfile("docker")).thenReturn(existingProfile)

        putWithApiHeader(controller.controllerPath("/docker"), ['if-match': 'wrong-digest'], jsonPayload)

        assertThatResponse()
          .isPreconditionFailed()
          .hasContentType(controller.mimeType)
          .hasJsonMessage(etagDoesNotMatch("Cluster Profile", "docker"))
      }

      @Test
      void 'should return 404 if the profile does not exists'() {
        when(clusterProfilesService.findProfile("docker")).thenReturn(null)
        putWithApiHeader(controller.controllerPath("/docker"), ['if-match': 'wrong-digest'], [:])

        assertThatResponse()
          .isNotFound()
          .hasContentType(controller.mimeType)
          .hasJsonMessage(controller.entityType.notFoundMessage("docker"))
      }

      @Test
      void 'should return 422 if attempted rename'() {
        def existingCluster = new ClusterProfile("docker", "cd.go.docker", create("DockerURI", false, "http://foo"))
        def jsonPayload = [
          id        : 'docker-new',
          plugin_id : 'cd.go.docker',
          properties: [
            [
              "key"  : "DockerURI",
              "value": "http://new-uri"
            ]
          ]]

        when(entityHashingService.hashForEntity(existingCluster)).thenReturn('some-digest')
        when(clusterProfilesService.findProfile("docker")).thenReturn(existingCluster)

        putWithApiHeader(controller.controllerPath("/docker"), ['if-match': 'some-digest'], jsonPayload)

        assertThatResponse()
          .isUnprocessableEntity()
          .hasContentType(controller.mimeType)
          .hasJsonMessage(renameOfEntityIsNotSupportedMessage('Cluster Profile'))
      }

      @Test
      void 'should return 422 for validation error'() {
        def existingCluster = new ClusterProfile("docker", "cd.go.docker", create("DockerURI", false, "http://foo"))
        def jsonPayload = [
          id        : 'docker',
          plugin_id : 'cd.go.docker',
          properties: [
            [
              "key"  : "DockerURI",
              "value": "http://foo"
            ]
          ]]

        when(entityHashingService.hashForEntity(existingCluster)).thenReturn('some-digest')
        when(clusterProfilesService.findProfile("docker")).thenReturn(existingCluster)

        when(clusterProfilesService.update(any() as ClusterProfile, any(), any())).then({ InvocationOnMock invocation ->
          ClusterProfile clusterProfile = invocation.getArgument(0)
          clusterProfile.addError("plugin_id", "Plugin not installed.")
          HttpLocalizedOperationResult result = invocation.getArgument(2)
          result.unprocessableEntity("validation failed")
        })

        putWithApiHeader(controller.controllerPath("/docker"), ['if-match': 'some-digest'], jsonPayload)

        def expectedResponseBody = [
          message: "validation failed",
          data   : [
            id        : "docker",
            plugin_id : "cd.go.docker",
            properties: [[key: "DockerURI", value: "http://foo"]],
            errors    : [plugin_id: ["Plugin not installed."]]
          ]
        ]

        assertThatResponse()
          .isUnprocessableEntity()
          .hasContentType(controller.mimeType)
          .hasJsonBody(new JsonBuilder(expectedResponseBody).toString())
      }
    }
  }
}
