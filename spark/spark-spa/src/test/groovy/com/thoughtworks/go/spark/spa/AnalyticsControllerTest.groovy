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
package com.thoughtworks.go.spark.spa

import com.thoughtworks.go.api.mocks.MockHttpServletResponseAssert
import com.thoughtworks.go.config.PipelineConfig
import com.thoughtworks.go.config.PipelineConfigs
import com.thoughtworks.go.domain.PipelineGroups
import com.thoughtworks.go.plugin.access.analytics.AnalyticsExtension
import com.thoughtworks.go.plugin.domain.analytics.AnalyticsData
import com.thoughtworks.go.server.service.PipelineConfigService
import com.thoughtworks.go.spark.*
import com.thoughtworks.go.spark.mocks.StubTemplateEngine
import com.thoughtworks.go.spark.spring.SpaAuthorizationHelper
import com.thoughtworks.go.util.json.JsonHelper
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.invocation.InvocationOnMock
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.quality.Strictness
import spark.ModelAndView
import spark.Request
import spark.Response

import static java.lang.String.format
import static org.mockito.ArgumentMatchers.any
import static org.mockito.Mockito.*

@MockitoSettings(strictness = Strictness.LENIENT)
class AnalyticsControllerTest implements ControllerTrait<AnalyticsController>, SecurityServiceTrait {
  AnalyticsExtension analyticsExtension = mock(AnalyticsExtension.class)
  PipelineConfigService pipelineConfigService = mock(PipelineConfigService.class)

  @Override
  AnalyticsController createControllerInstance() {
    return new AnalyticsController(new SpaAuthorizationHelper(securityService, goConfigService), templateEngine, systemEnvironment, analyticsExtension, pipelineConfigService)
  }

  @Nested
  class Index {
    @Nested
    class Load implements PipelinesHelperTrait {
      @Test
      void "should provide pipeline config data"() {
        PipelineConfigs group1 = pipelinesFor("pipe1", "pipe2")
        PipelineConfigs group2 = pipelinesFor("pipe3", "pipe4")
        def pipelineGroups = new PipelineGroups(group1, group2)
        when(pipelineConfigService.viewableGroupsFor(currentUsername())).thenReturn(pipelineGroups)

        get(controller.controllerPath())

        String expectedBody = new StubTemplateEngine().render(
          new ModelAndView([
            viewTitle: "Analytics",
            pipelines: JsonHelper.toJson(["pipe1", "pipe2", "pipe3", "pipe4"])
          ], "analytics/index.ftlh")
        )

        assertThatResponse()
          .isOk()
          .hasBody(expectedBody)
      }

      @BeforeEach
      void setUp() {
        loginAsAdmin()
      }
    }

    @Nested
    class Security implements SecurityTestTrait, AdminUserSecurity {
      @Delegate ControllerTrait<AnalyticsController> c = AnalyticsControllerTest.this
      @Delegate SecurityServiceTrait s = AnalyticsControllerTest.this

      @Override
      String getControllerMethodUnderTest() {
        return "index"
      }

      @Override
      void makeHttpCall() {
        get(controller.controllerBasePath())
      }
    }

  }

  @Nested
  class ShowAnalytics {
    @Nested
    class Fetch {
      @Test
      void "should return analytics data"() {
        AnalyticsData expected = new AnalyticsData(JsonHelper.toJson([1, 2, 3]), "/path/to/template")
        when(analyticsExtension.getAnalytics("pluginId", "pipeline", "metric", Map.of("pipeline_name", getPipelineName()))).thenReturn(expected)
        get(controller.controllerPath("pluginId", "pipeline", "metric") + "?pipeline_name=" + getPipelineName())

        assertThatResponse().isOk().hasJsonBody(expected.toMap())
      }

      @Test
      void "should fetch analytics on a post request"() {
        AnalyticsData expected = new AnalyticsData(JsonHelper.toJson([1, 2, 3]), "/path/to/template")

        when(analyticsExtension.getAnalytics("pluginId", "vsm", "metric", Collections.emptyMap())).thenReturn(expected)

        post(controller.controllerPath("pluginId", "vsm", "metric"), Collections.emptyMap())

        assertThatResponse().isOk().hasJsonBody(expected.toMap())
      }

      @Test
      void "should escape plugin id when analytics cannot be generated"() {
        when(analyticsExtension.getAnalytics("<b>plugin", "vsm", "metric", Collections.emptyMap())).thenThrow(new RuntimeException("no such plugin"))

        get(controller.controllerPath("%3Cb%3Eplugin", "vsm", "metric"))

        assertThatResponse()
          .hasStatus(500)
          .hasBody("Error generating analytics from plugin - &lt;b&gt;plugin")
      }

      @Test
      void "should escape pipeline name when pipeline does not exist"() {
        get(controller.controllerPath("pluginId", "pipeline", "metric") + "?pipeline_name=%3Cb%3Epipeline")

        assertThatResponse()
          .hasStatus(404)
          .hasBody("Cannot generate analytics. Pipeline with name: '&lt;b&gt;pipeline' not found.")
      }

      String getPipelineName() {
        return "testPipeline"
      }

      @BeforeEach
      void setUp() {
        when(pipelineConfigService.pipelineConfigNamed(getPipelineName())).thenReturn(mock(PipelineConfig.class))
        loginAsAdmin()
      }
    }

    @Nested
    class Security implements SecurityTestTrait, PipelineAccessSecurity {
      @Delegate ControllerTrait<AnalyticsController> c = AnalyticsControllerTest.this
      @Delegate SecurityServiceTrait s = AnalyticsControllerTest.this

      @Test
      void "should allow agent analytics for normal users"() {
        loginAsUser()

        get(controller.controllerPath("plugin/agent/metric"))
        assertRequestAllowed()
      }

      @Test
      void "should disallow agent analytics for normal users when admin-only toggle is enabled"() {
        when(systemEnvironment.enableAnalyticsOnlyForAdmins()).thenReturn(true)

        loginAsUser()

        get(controller.controllerPath("plugin/agent/metric"))
        assertRequestForbidden()
      }

      @Test
      void "should allow agent analytics for admins when admin-only toggle is enabled"() {
        when(systemEnvironment.enableAnalyticsOnlyForAdmins()).thenReturn(true)

        loginAsAdmin()

        get(controller.controllerPath("plugin/agent/metric"))
        assertRequestAllowed()
      }

      @Test
      void "should disallow pipeline view users when admin-only toggle is enabled"() {
        when(systemEnvironment.enableAnalyticsOnlyForAdmins()).thenReturn(true)

        loginAsPipelineViewUser(pipelineName: pipelineName)

        makeHttpCall()
        assertRequestForbidden()
      }

      @Test
      void "should only allow admins when admin-only toggle is enabled"() {
        when(systemEnvironment.enableAnalyticsOnlyForAdmins()).thenReturn(true)

        loginAsAdmin()

        makeHttpCall()
        assertRequestAllowed()
      }

      @Test
      void "should allow all users to view VSM analytics"() {
        when(systemEnvironment.enableAnalyticsOnlyForAdmins()).thenReturn(false)

        loginAsUser()

        get(controller.controllerPath("plugin/vsm/metric"))
        assertRequestAllowed()
      }

      @Test
      void "should allow all users to view drilldown analytics"() {
        when(systemEnvironment.enableAnalyticsOnlyForAdmins()).thenReturn(false)

        loginAsUser()

        get(controller.controllerPath("plugin/drilldown/metric"))
        assertRequestAllowed()
      }

      @Test
      void "should return 404 when pipeline does not exist"() {
        when(AnalyticsControllerTest.this.pipelineConfigService.pipelineConfigNamed(getPipelineName())).thenReturn(null)
        loginAsPipelineViewUser(pipelineName: pipelineName)

        makeHttpCall()
        assertRequestMissing()
      }

      @Override
      def assertRequestAllowed() {
        ((MockHttpServletResponseAssert) assertThatResponse())
          .hasStatus(99999)
          .hasContentType("application/json")
          .hasBody("{\"data\": \"rendered ${this.reachedControllerMessage}\"}".toString())

        verify(controller)."${controllerMethodUnderTest}"(any(), any())
      }

      void assertRequestMissing() {
        verify(controller, never())."${controllerMethodUnderTest}"(any(), any())

        ((MockHttpServletResponseAssert) assertThatResponse())
          .hasContentType("text/html")
          .hasStatus(404)
          .hasBody(format("Cannot generate analytics. Pipeline with name: '%s' not found.", pipelineName))
      }

      @Override
      void stubControllerAction() {
        this.reachedControllerMessage = UUID.randomUUID().toString()
        doAnswer({ InvocationOnMock invocation ->
          Response res = invocation.getArgument(1)
          res.status(99999)
          res.type("application/json")
          return "{\"data\": \"rendered ${this.reachedControllerMessage}\"}".toString()
        }).when(controller)."${controllerMethodUnderTest}"(any() as Request, any() as Response)

      }

      @Override
      String getControllerMethodUnderTest() {
        return "showAnalytics"
      }

      @Override
      void makeHttpCall() {
        get(controller.controllerPath("pluginId", "pipeline", "metric") + "?pipeline_name=" + getPipelineName())
      }

      @Override
      PipelineSpecifier getPipelineSpecifier() {
        new PipelineSpecifier(pipelineName: "testPipeline")
      }

      @BeforeEach
      void setUp() {
        stubControllerAction()
        when(AnalyticsControllerTest.this.pipelineConfigService.pipelineConfigNamed(getPipelineName())).thenReturn(mock(PipelineConfig.class))
      }
    }
  }

}
