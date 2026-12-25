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
package com.thoughtworks.go.apiv7.admin.templateconfig

import com.thoughtworks.go.api.SecurityTestTrait
import com.thoughtworks.go.api.spring.ApiAuthorizationHelper
import com.thoughtworks.go.apiv7.admin.templateconfig.representers.ParametersRepresenter
import com.thoughtworks.go.apiv7.admin.templateconfig.representers.TemplateConfigRepresenter
import com.thoughtworks.go.apiv7.admin.templateconfig.representers.TemplatesConfigRepresenter
import com.thoughtworks.go.config.*
import com.thoughtworks.go.security.GoCipher
import com.thoughtworks.go.server.service.EntityHashingService
import com.thoughtworks.go.server.service.TemplateConfigService
import com.thoughtworks.go.server.service.result.HttpLocalizedOperationResult
import com.thoughtworks.go.spark.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.mockito.Mock
import org.mockito.invocation.InvocationOnMock
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.quality.Strictness

import static com.thoughtworks.go.api.base.JsonUtils.toObjectString
import static com.thoughtworks.go.config.CaseInsensitiveString.cis
import static com.thoughtworks.go.helper.PipelineTemplateConfigMother.createTemplateWithParams
import static net.javacrumbs.jsonunit.assertj.JsonAssertions.assertThatJson
import static org.assertj.core.api.Assertions.assertThat
import static org.mockito.ArgumentMatchers.any
import static org.mockito.ArgumentMatchers.eq
import static org.mockito.Mockito.*

@MockitoSettings(strictness = Strictness.LENIENT)
class TemplateConfigControllerV7Test implements SecurityServiceTrait, ControllerTrait<TemplateConfigControllerV7> {

  private PipelineTemplateConfig template

  @BeforeEach
  void setUp() {
    template = new PipelineTemplateConfig(cis('some-template'), new StageConfig(cis('stage'), new JobConfigs(new JobConfig(cis('job')))))
  }

  @Mock
  private TemplateConfigService templateConfigService

  @Mock
  private EntityHashingService entityHashingService


  @Override
  TemplateConfigControllerV7 createControllerInstance() {
    return new TemplateConfigControllerV7(templateConfigService, new ApiAuthorizationHelper(securityService, goConfigService), entityHashingService)
  }

  @Nested
  class Index {

    @Nested
    class Security implements SecurityTestTrait, AnyAdminUserSecurity {
      @Delegate SecurityServiceTrait s = TemplateConfigControllerV7Test.this
      @Delegate ControllerTrait<TemplateConfigControllerV7> c = TemplateConfigControllerV7Test.this

      @Override
      String getControllerMethodUnderTest() {
        return "index"
      }

      @Override
      void makeHttpCall() {
        getWithApiHeader(controller.controllerPath())
      }
    }

    @Nested
    class AsAdmin {

      @Test
      void 'should list all templates'() {
        loginAsAdmin()

        def templates = new TemplateToPipelines(cis("template"), true, true)
        templates.add(new PipelineEditabilityInfo(cis("pipeline1"), true, true))
        templates.add(new PipelineEditabilityInfo(cis("pipeline2"), false, true))

        when(templateConfigService.getTemplatesList(any())).thenReturn([templates])

        getWithApiHeader(controller.controllerPath())

        assertThatResponse()
          .isOk()
          .hasBodyWithJsonObject(TemplatesConfigRepresenter, [templates])
      }
    }
  }

  @Nested
  class Show {

    @Nested
    class Security implements SecurityTestTrait, TemplateViewUserSecurity {
      @Delegate SecurityServiceTrait s = TemplateConfigControllerV7Test.this
      @Delegate ControllerTrait<TemplateConfigControllerV7> c = TemplateConfigControllerV7Test.this

      @Override
      String getControllerMethodUnderTest() {
        return "show"
      }

      @Override
      void makeHttpCall() {
        getWithApiHeader(controller.controllerPath('/t1'))
      }
    }

    @Nested
    class AsAdmin {
      private HttpLocalizedOperationResult result

      @BeforeEach
      void setUp() {
        loginAsAdmin()
        result = new HttpLocalizedOperationResult()
      }

      @Test
      void 'should render the template of specified name'() {
        when(entityHashingService.hashForEntity(any(PipelineTemplateConfig) as PipelineTemplateConfig)).thenReturn('digest')
        when(templateConfigService.loadForView('template', result)).thenReturn(template)

        getWithApiHeader(controller.controllerPath("/template"))

        assertThatResponse()
          .isOk()
          .hasBodyWithJsonObject(TemplateConfigRepresenter, template)

      }

      @Test
      void "should return 304 for show pipeline config if etag sent in request is fresh"() {

        when(entityHashingService.hashForEntity(any(PipelineTemplateConfig) as PipelineTemplateConfig)).thenReturn('digest_for_template_config')
        when(templateConfigService.loadForView("template", result)).thenReturn(template)

        getWithApiHeader(controller.controllerPath('/template'), ['if-none-match': '"digest_for_template_config"'])

        assertThatResponse()
          .isNotModified()
          .hasContentType(controller.mimeType)
      }

      @Test
      void 'should return 404 if the template does not exist'() {
        when(templateConfigService.loadForView('non-existent-template', result)).thenReturn(null)

        getWithApiHeader(controller.controllerPath("/non-existent-template"))

        assertThatResponse()
          .isNotFound()
          .hasJsonMessage(controller.entityType.notFoundMessage("non-existent-template"))
          .hasContentType(controller.mimeType)

      }
    }
  }

  @Nested
  class AsUserWithMixedPermissions {
    @BeforeEach
    void setUp() {
      loginAsUser()
      when(securityService.hasViewPermissionForTemplate(any(), any() as CaseInsensitiveString)).thenReturn(true)
      when(securityService.hasAdminPermissionForTemplate(any(), eq(cis("editable")))).thenReturn(true)

      ["editable", "viewable"].each {
        def job = new JobConfig(cis("job"))
        job.variables.add(new EnvironmentVariableConfig(new GoCipher(), "password", "secret-of-$it", true))
        def config = new PipelineTemplateConfig(cis(it), new StageConfig(cis("stage"), new JobConfigs(job)))
        when(templateConfigService.loadForView(eq(it), any())).thenReturn(config)
      }
      when(entityHashingService.hashForEntity(any(PipelineTemplateConfig) as PipelineTemplateConfig)).thenReturn("digest")
    }

    @Test
    void 'should include encrypted values when user can administer'() {
      getWithApiHeader(controller.controllerPath("/editable"))

      assertThatResponse().isOk().hasEtag('"digest"')
      assertThatJson(response.contentAsString).node("stages[0].jobs[0].environment_variables").isEqualTo([[name: "password", secure: true, encrypted_value: encrypted("editable")]])
    }

    @Test
    void 'should hide encrypted values with a different etag when user can only view'() {
      getWithApiHeader(controller.controllerPath("/viewable"))

      assertThatResponse().isOk()
      assertThatJson(response.contentAsString).node("stages[0].jobs[0].environment_variables").isEqualTo([[name: "password", secure: true]])
      assertThat(response.getHeader("ETag")).isNotNull().isNotEqualTo('"digest"')
    }

    private static String encrypted(String id) {
      new GoCipher().encrypt("secret-of-$id")
    }
  }

  @Nested
  class Destroy {

    private HttpLocalizedOperationResult result

    @Nested
    class Security implements SecurityTestTrait, TemplateAdminUserSecurity {
      @Delegate SecurityServiceTrait s = TemplateConfigControllerV7Test.this
      @Delegate ControllerTrait<TemplateConfigControllerV7> c = TemplateConfigControllerV7Test.this

      @Override
      String getControllerMethodUnderTest() {
        return "destroy"
      }

      @Override
      void makeHttpCall() {
        deleteWithApiHeader(controller.controllerPath('/t1'))
      }
    }

    @Nested
    class AsAdmin {
      @BeforeEach
      void setUp() {
        loginAsAdmin()
        result = new HttpLocalizedOperationResult()
      }

      @Test
      void 'should raise an error if template is not found'() {
        when(templateConfigService.loadForView("foo", result)).thenReturn(null)

        deleteWithApiHeader(controller.controllerPath("/foo"))

        assertThatResponse()
          .isNotFound()
          .hasJsonMessage(controller.entityType.notFoundMessage("foo"))
          .hasContentType(controller.mimeType)
      }

      @Test
      void 'should render the success message on deleting a template'() {
        when(templateConfigService.loadForView("some-template", result)).thenReturn(template)
        doAnswer({ InvocationOnMock invocation ->
          result = invocation.getArgument(2)
          result.setMessage("The template 'some-template' was deleted successfully.")
        }).when(templateConfigService).deleteTemplateConfig(any(), eq(template), eq(result))

        deleteWithApiHeader(controller.controllerPath("/some-template"))

        assertThatResponse()
          .isOk()
          .hasJsonMessage("The template 'some-template' was deleted successfully.")
      }

      @Test
      void 'should render the validation errors on failure to delete'() {
        when(templateConfigService.loadForView("some-template", result)).thenReturn(template)

        doAnswer({ InvocationOnMock invocation ->
          result = invocation.getArgument(2)
          result.unprocessableEntity("Save failed. Validation failed.")
        }).when(templateConfigService).deleteTemplateConfig(any(), eq(template), eq(result))

        deleteWithApiHeader(controller.controllerPath("/some-template"))

        assertThatResponse()
          .isUnprocessableEntity()
          .hasJsonMessage("Save failed. Validation failed.")
      }
    }
  }

  @Nested
  class Create {

    @Nested
    class Security implements SecurityTestTrait, SomeGroupAdminUserSecurity {
      @Delegate SecurityServiceTrait s = TemplateConfigControllerV7Test.this
      @Delegate ControllerTrait<TemplateConfigControllerV7> c = TemplateConfigControllerV7Test.this

      @Override
      String getControllerMethodUnderTest() {
        return "create"
      }

      @Override
      void makeHttpCall() {
        postWithApiHeader(controller.controllerPath(), [])
      }
    }

    @Nested
    class AsAdmin {

      private HttpLocalizedOperationResult result

      @BeforeEach
      void setUp() {
        loginAsAdmin()
        result = new HttpLocalizedOperationResult()
      }

      @Test
      void 'should deserialize template from given parameters'() {
        doNothing().when(templateConfigService).createTemplateConfig(any(), any(PipelineTemplateConfig.class) as PipelineTemplateConfig, eq(result) )

        postWithApiHeader(controller.controllerPath(), templateHash)

        assertThatResponse()
        .isOk()
        .hasBodyWithJsonObject(TemplateConfigRepresenter, template)
      }

      @Test
      void 'should fail to save if there are validation errors'() {
        doAnswer({ InvocationOnMock invocation ->
          result = invocation.getArgument(2)
          result.unprocessableEntity("Save failed.")
        }).when(templateConfigService).createTemplateConfig(any(), eq(template), eq(result))

        postWithApiHeader(controller.controllerPath(), templateHash)

        assertThatResponse()
        .isUnprocessableEntity()
        .hasJsonMessage("Save failed.")
      }

      @Test
      void 'should fail if name is blank'() {
        postWithApiHeader(controller.controllerPath(), [stages: []])

        assertThatResponse()
          .isUnprocessableEntity()
          .hasJsonMessage("Template name must be specified for creating a template.")
      }
    }
  }

  @Nested
  class Update {

    @Nested
    class Security implements SecurityTestTrait, TemplateAdminUserSecurity {
      @Delegate SecurityServiceTrait s = TemplateConfigControllerV7Test.this
      @Delegate ControllerTrait<TemplateConfigControllerV7> c = TemplateConfigControllerV7Test.this

      @Override
      String getControllerMethodUnderTest() {
        return "update"
      }

      @Override
      void makeHttpCall() {
        putWithApiHeader(controller.controllerPath('/foo'), [
          'accept'      : controller.mimeType,
          'If-Match'    : 'cached-digest',
          'content-type': 'application/json'
        ], toObjectString({ TemplateConfigRepresenter.toJSON(it, TemplateConfigControllerV7Test.this.template) }))
      }
    }

    @Nested
    class AsAdmin {

      private HttpLocalizedOperationResult result

      @BeforeEach
      void setUp() {
        loginAsAdmin()
        result = new HttpLocalizedOperationResult()
      }

      @Test
      void 'should deserialize template from given parameters'() {
        when(templateConfigService.loadForView("some-template", result)).thenReturn(template)
        when(entityHashingService.hashForEntity(template)).thenReturn("digest")

        doNothing().when(templateConfigService).updateTemplateConfig(any(), any(PipelineTemplateConfig.class) as PipelineTemplateConfig, eq(result), eq("digest"))

        def headers = [
          'accept'      : controller.mimeType,
          'If-Match'    : 'digest',
          'content-type': 'application/json'
        ]

        putWithApiHeader(controller.controllerPath("/some-template"), headers, templateHash)

        assertThatResponse()
          .isOk()
          .hasBodyWithJsonObject(TemplateConfigRepresenter, template)
      }

      @Test
      void 'should not allow rename of template name'() {
        when(templateConfigService.loadForView('some-template', result)).thenReturn(template)

        def headers = [
          'accept'      : controller.mimeType,
          'If-Match'    : 'digest',
          'content-type': 'application/json'
        ]


        putWithApiHeader(controller.controllerPath("/some-template"), headers, [
          name: 'some-other-template',
          stages: [
            [
              name: 'stage',
              jobs: [
                [
                  name: 'job'
                ]
              ]
            ]
          ]
        ])

        assertThatResponse()
          .isUnprocessableEntity()
          .hasJsonMessage("Renaming of templates is not supported by this API.")
      }


      @Test
      void 'should fail update if etag does not match' () {
        when(templateConfigService.loadForView("some-template", result)).thenReturn(template)

        when(entityHashingService.hashForEntity(any(PipelineTemplateConfig.class) as PipelineTemplateConfig)).thenReturn("another-etag")

        def headers = [
          'accept'      : controller.mimeType,
          'If-Match'    : 'digest',
          'content-type': 'application/json'
        ]

        putWithApiHeader(controller.controllerPath("/some-template"), headers, templateHash)

        assertThatResponse()
          .isPreconditionFailed()
          .hasJsonMessage("Someone has modified the configuration for template 'some-template'. Please update your copy of the config with the changes and try again.")
      }

      @Test
      void 'should not update existing material if validations fail' () {
        when(templateConfigService.loadForView("some-template", result)).thenReturn(template)

        when(entityHashingService.hashForEntity(any(PipelineTemplateConfig.class) as PipelineTemplateConfig)).thenReturn("digest")

        doAnswer({ InvocationOnMock invocation ->
          result = invocation.getArgument(2)
          result.unprocessableEntity("some error")
        }).when(templateConfigService).updateTemplateConfig(any(), eq(template), eq(result), eq("digest"))

        def headers = [
          'accept'      : controller.mimeType,
          'If-Match'    : 'digest',
          'content-type': 'application/json'
        ]

        putWithApiHeader(controller.controllerPath("/some-template"), headers, templateHash)

        assertThatResponse()
          .isUnprocessableEntity()
          .hasJsonMessage("some error")
      }
    }
  }

  def templateHash =
  [
    name: 'some-template',
    stages: [
      [
        name: 'stage',
        jobs: [
          [
            name: 'job'
          ]
        ]
      ]
    ]
  ]

  @Nested
  class Parameters {
    @Nested
    class Security implements SecurityTestTrait, TemplateViewUserSecurity {
      @Delegate SecurityServiceTrait s = TemplateConfigControllerV7Test.this
      @Delegate ControllerTrait<TemplateConfigControllerV7> c = TemplateConfigControllerV7Test.this

      @Override
      String getControllerMethodUnderTest() {
        return "showParameters"
      }

      @Override
      void makeHttpCall() {
        getWithApiHeader(controller.controllerPath('/t1/parameters'))
      }
    }

    @Nested
    class AsAdmin {
      private HttpLocalizedOperationResult result

      @BeforeEach
      void setUp() {
        loginAsAdmin()
        result = new HttpLocalizedOperationResult()
      }

      @Test
      void 'should render the parameters for the template of specified name'() {
        def templateName = "template-name"
        def templateConfig = createTemplateWithParams(templateName, "param1", "param2")
        when(entityHashingService.hashForEntity(any(ParamsConfig) as ParamsConfig)).thenReturn('digest_for_parameters')
        when(entityHashingService.hashForEntity(any(PipelineTemplateConfig) as PipelineTemplateConfig)).thenReturn('digest')
        when(templateConfigService.loadForView(templateName, result)).thenReturn(templateConfig)

        getWithApiHeader(controller.controllerPath("/${templateName}/parameters"))

        assertThatResponse()
          .isOk()
          .hasEtag('"digest_for_parameters"')
          .hasBodyWithJsonObject(ParametersRepresenter, templateName, templateConfig.referredParams())
      }

      @Test
      void "should return 304 for show template parameters if etag sent in request is fresh"() {
        when(entityHashingService.hashForEntity(any(ParamsConfig) as ParamsConfig)).thenReturn('digest_for_parameters')
        when(templateConfigService.loadForView("template", result)).thenReturn(template)

        getWithApiHeader(controller.controllerPath('/template/parameters'), ['if-none-match': '"digest_for_parameters"'])

        assertThatResponse()
          .isNotModified()
          .hasContentType(controller.mimeType)
      }

      @Test
      void 'should return 404 if the template does not exist'() {
        when(templateConfigService.loadForView('non-existent-template', result)).thenReturn(null)

        getWithApiHeader(controller.controllerPath("/non-existent-template/parameters"))

        assertThatResponse()
          .isNotFound()
          .hasJsonMessage(controller.entityType.notFoundMessage("non-existent-template"))
          .hasContentType(controller.mimeType)

      }
    }
  }

}
