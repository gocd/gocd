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
package com.thoughtworks.go.apiv1.admin.encryption.spring;

import com.thoughtworks.go.api.spring.ApiAuthorizationHelper;
import com.thoughtworks.go.apiv1.admin.encryption.EncryptionControllerDelegate;
import com.thoughtworks.go.security.GoCipher;
import com.thoughtworks.go.spark.GlobalExceptionMapper;
import com.thoughtworks.go.spark.spring.SparkSpringController;
import com.thoughtworks.go.util.SystemEnvironment;
import io.github.bucket4j.TimeMeter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class EncryptionController implements SparkSpringController {
    private static final int DEFAULT_REQUESTS_PER_MINUTE = SystemEnvironment.getMaxEncryptionAPIRequestsPerMinute();
    private final EncryptionControllerDelegate delegate;

    @Autowired
    public EncryptionController(ApiAuthorizationHelper apiAuthorizationHelper) {
        delegate = new EncryptionControllerDelegate(apiAuthorizationHelper, new GoCipher(), DEFAULT_REQUESTS_PER_MINUTE, TimeMeter.SYSTEM_NANOTIME);
    }

    @Override
    public void setupRoutes(GlobalExceptionMapper exceptionMapper) {
        delegate.setupCommonFilters();
        delegate.setupRoutes(exceptionMapper);
    }
}
