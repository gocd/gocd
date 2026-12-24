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
import com.thoughtworks.go.config.commands.EntityConfigUpdateCommand;
import com.thoughtworks.go.config.exceptions.GoConfigInvalidException;
import com.thoughtworks.go.config.update.CreatePipelineConfigsCommand;
import com.thoughtworks.go.config.update.DeletePipelineConfigsCommand;
import com.thoughtworks.go.config.update.UpdatePipelineConfigsCommand;
import com.thoughtworks.go.server.domain.Username;
import com.thoughtworks.go.server.service.result.HttpLocalizedOperationResult;
import com.thoughtworks.go.util.ReflectionUtil;
import org.apache.http.HttpStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static com.thoughtworks.go.config.CaseInsensitiveString.cis;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class PipelineConfigsServiceTest {

    @Mock
    private GoConfigService goConfigService;
    @Mock
    private SecurityService securityService;
    @Mock
    private EntityHashingService entityHashingService;

    private PipelineConfigsService service;
    private Username validUser;
    private HttpLocalizedOperationResult result;

    @BeforeEach
    public void setUp() {
        validUser = new Username(cis("validUser"));
        service = new PipelineConfigsService(goConfigService, securityService, entityHashingService);
        result = new HttpLocalizedOperationResult();

        ReflectionUtil.setField(new BasicCruiseConfig(), "md5", "md5");
    }

    @Test
    public void shouldInvokeUpdateConfigCommand_updateGroupAuthorization() {
        Authorization authorization = new Authorization(new OperationConfig(new AdminUser(validUser.getUsername())));
        PipelineConfigs pipelineConfigs = new BasicPipelineConfigs("group", authorization);

        when(entityHashingService.hashForEntity(pipelineConfigs)).thenReturn("digest");
        service.updateGroup(validUser, pipelineConfigs, pipelineConfigs, result);

        @SuppressWarnings("unchecked") ArgumentCaptor<EntityConfigUpdateCommand<?>> commandCaptor = ArgumentCaptor.forClass(EntityConfigUpdateCommand.class);
        verify(goConfigService).updateConfig(commandCaptor.capture(), eq(validUser));
        UpdatePipelineConfigsCommand command = (UpdatePipelineConfigsCommand) commandCaptor.getValue();

        assertThat(ReflectionUtil.<Object>getField(command, "oldPipelineGroup")).isEqualTo(pipelineConfigs);
        assertThat(ReflectionUtil.<Object>getField(command, "newPipelineGroup")).isEqualTo(pipelineConfigs);
        assertThat(ReflectionUtil.<Object>getField(command, "digest")).isEqualTo("digest");
        assertThat(ReflectionUtil.<Object>getField(command, "result")).isEqualTo(result);
        assertThat(ReflectionUtil.<Object>getField(command, "currentUser")).isEqualTo(validUser);
        assertThat(ReflectionUtil.<Object>getField(command, "entityHashingService")).isEqualTo(entityHashingService);
        assertThat(ReflectionUtil.<Object>getField(command, "securityService")).isEqualTo(securityService);
    }

    @Test
    public void shouldReturnUpdatedPipelineConfigs_whenSuccessful_updateGroupAuthorization() {
        Authorization authorization = new Authorization(new OperationConfig(new AdminUser(validUser.getUsername())));
        PipelineConfigs pipelineConfigs = new BasicPipelineConfigs("group", authorization);
        doAnswer(invocation -> {
            UpdatePipelineConfigsCommand command = invocation.getArgument(0);
            ReflectionUtil.setField(command, "preprocessedPipelineConfigs", pipelineConfigs);
            return null;
        }).when(goConfigService).updateConfig(any(), eq(validUser));

        PipelineConfigs updatedPipelineConfigs = service.updateGroup(validUser, pipelineConfigs, pipelineConfigs, result);

        assertThat(updatedPipelineConfigs.getAuthorization()).isEqualTo(authorization);
        assertThat(updatedPipelineConfigs.getGroup()).isEqualTo("group");
    }

    @Test
    public void shouldReturnUnprocessableEntity_whenConfigInvalid_updateGroupAuthorization() {
        Authorization authorization = new Authorization(new OperationConfig(new AdminUser(validUser.getUsername())));
        PipelineConfigs pipelineConfigs = new BasicPipelineConfigs("group", authorization);
        doThrow(new GoConfigInvalidException(null, "error message")).when(goConfigService).updateConfig(any(), eq(validUser));

        service.updateGroup(validUser, pipelineConfigs, pipelineConfigs, result);

        assertThat(result.httpCode()).isEqualTo(HttpStatus.SC_UNPROCESSABLE_ENTITY);
        assertThat(result.message()).isEqualTo("Validations failed for pipelines 'group'. Error(s): [error message]. Please correct and resubmit.");
    }

    @Test
    public void shouldReturnInternalServerError_whenExceptionThrown_updateGroupAuthorization() {
        Authorization authorization = new Authorization(new OperationConfig(new AdminUser(validUser.getUsername())));
        PipelineConfigs pipelineConfigs = new BasicPipelineConfigs("group", authorization);
        doThrow(new RuntimeException("server error")).when(goConfigService).updateConfig(any(), eq(validUser));

        service.updateGroup(validUser, pipelineConfigs, pipelineConfigs, result);

        assertThat(result.httpCode()).isEqualTo(HttpStatus.SC_INTERNAL_SERVER_ERROR);
        assertThat(result.message()).isEqualTo("Save failed. server error");
    }

    @Test
    public void shouldInvokeDeleteConfigCommand_deleteGroup() {
        Authorization authorization = new Authorization(new OperationConfig(new AdminUser(validUser.getUsername())));
        PipelineConfigs pipelineConfigs = new BasicPipelineConfigs("group", authorization);

        service.deleteGroup(validUser, pipelineConfigs, result);

        @SuppressWarnings("unchecked") ArgumentCaptor<EntityConfigUpdateCommand<?>> commandCaptor = ArgumentCaptor.forClass(EntityConfigUpdateCommand.class);
        verify(goConfigService).updateConfig(commandCaptor.capture(), eq(validUser));
        DeletePipelineConfigsCommand command = (DeletePipelineConfigsCommand) commandCaptor.getValue();

        assertThat(ReflectionUtil.<Object>getField(command, "group")).isEqualTo(pipelineConfigs);
        assertThat(ReflectionUtil.<Object>getField(command, "result")).isEqualTo(result);
        assertThat(ReflectionUtil.<Object>getField(command, "currentUser")).isEqualTo(validUser);
        assertThat(ReflectionUtil.<Object>getField(command, "securityService")).isEqualTo(securityService);
    }

    @Test
    public void shouldReturnUnprocessableEntity_whenConfigInvalid_deleteGroup() {
        Authorization authorization = new Authorization(new OperationConfig(new AdminUser(validUser.getUsername())));
        PipelineConfigs pipelineConfigs = new BasicPipelineConfigs("group", authorization);
        doThrow(new GoConfigInvalidException(null, "error message")).when(goConfigService).updateConfig(any(), eq(validUser));

        service.deleteGroup(validUser, pipelineConfigs, result);

        assertThat(result.httpCode()).isEqualTo(HttpStatus.SC_UNPROCESSABLE_ENTITY);
        assertThat(result.message()).isEqualTo("Validations failed for pipelines 'group'. Error(s): [error message]. Please correct and resubmit.");
    }

    @Test
    public void shouldReturnInternalServerError_whenExceptionThrown_deleteGroup() {
        Authorization authorization = new Authorization(new OperationConfig(new AdminUser(validUser.getUsername())));
        PipelineConfigs pipelineConfigs = new BasicPipelineConfigs("group", authorization);
        doThrow(new RuntimeException("server error")).when(goConfigService).updateConfig(any(), eq(validUser));

        service.deleteGroup(validUser, pipelineConfigs, result);

        assertThat(result.httpCode()).isEqualTo(HttpStatus.SC_INTERNAL_SERVER_ERROR);
        assertThat(result.message()).isEqualTo("Save failed. server error");
    }

    @Test
    public void shouldInvokeCreateConfigCommand_createGroup() {
        Authorization authorization = new Authorization(new OperationConfig(new AdminUser(validUser.getUsername())));
        PipelineConfigs pipelineConfigs = new BasicPipelineConfigs("group", authorization);

        service.createGroup(validUser, pipelineConfigs, result);

        @SuppressWarnings("unchecked") ArgumentCaptor<EntityConfigUpdateCommand<?>> commandCaptor = ArgumentCaptor.forClass(EntityConfigUpdateCommand.class);
        verify(goConfigService).updateConfig(commandCaptor.capture(), eq(validUser));
        CreatePipelineConfigsCommand command = (CreatePipelineConfigsCommand) commandCaptor.getValue();

        assertThat(ReflectionUtil.<Object>getField(command, "pipelineConfigs")).isEqualTo(pipelineConfigs);
        assertThat(ReflectionUtil.<Object>getField(command, "result")).isEqualTo(result);
        assertThat(ReflectionUtil.<Object>getField(command, "currentUser")).isEqualTo(validUser);
        assertThat(ReflectionUtil.<Object>getField(command, "securityService")).isEqualTo(securityService);
    }

    @Test
    public void shouldReturnUnprocessableEntity_whenConfigInvalid_createGroup() {
        Authorization authorization = new Authorization(new OperationConfig(new AdminUser(validUser.getUsername())));
        PipelineConfigs pipelineConfigs = new BasicPipelineConfigs("group", authorization);
        doThrow(new GoConfigInvalidException(null, "error message")).when(goConfigService).updateConfig(any(), eq(validUser));

        service.createGroup(validUser, pipelineConfigs, result);

        assertThat(result.httpCode()).isEqualTo(HttpStatus.SC_UNPROCESSABLE_ENTITY);
        assertThat(result.message()).isEqualTo("Validations failed for pipelines 'group'. Error(s): [error message]. Please correct and resubmit.");
    }

    @Test
    public void shouldReturnInternalServerError_whenExceptionThrown_createGroup() {
        Authorization authorization = new Authorization(new OperationConfig(new AdminUser(validUser.getUsername())));
        PipelineConfigs pipelineConfigs = new BasicPipelineConfigs("group", authorization);
        doThrow(new RuntimeException("server error")).when(goConfigService).updateConfig(any(), eq(validUser));

        service.createGroup(validUser, pipelineConfigs, result);

        assertThat(result.httpCode()).isEqualTo(HttpStatus.SC_INTERNAL_SERVER_ERROR);
        assertThat(result.message()).isEqualTo("Save failed. server error");
    }
}
