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
package com.thoughtworks.go.api.spring

import com.thoughtworks.go.api.ApiVersion
import com.thoughtworks.go.server.service.support.toggle.FeatureToggleService
import com.thoughtworks.go.spark.spring.Application
import com.thoughtworks.go.spark.spring.RouteInformationProvider
import com.thoughtworks.go.spark.spring.SparkSpringController
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.ListableBeanFactory
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider
import org.springframework.core.type.filter.AssignableTypeFilter
import spark.Spark

import static org.assertj.core.api.Assertions.assertThat
import static org.mockito.Mockito.mock

class RerouteLatestApisImplIntegrationTest {
    @AfterEach
    void tearDown() {
        Spark.stop()
        Spark.awaitStop()
    }

    @Test
    void 'all controllers can be registered together'() {
        def routeInformationProvider = new RouteInformationProvider()
        def rerouteLatestApis = new RerouteLatestApisImpl(routeInformationProvider, mock(FeatureToggleService), mock(ListableBeanFactory))

        //noinspection GroovyResultOfObjectAllocationIgnored
        new Application(routeInformationProvider, rerouteLatestApis, allControllers())

        assertThat(routeInformationProvider.routes).anyMatch({ it.acceptedType() == ApiVersion.LATEST_VERSION_MIMETYPE })
    }

    private static SparkSpringController[] allControllers() {
        def scanner = new ClassPathScanningCandidateComponentProvider(false)
        scanner.addIncludeFilter(new AssignableTypeFilter(SparkSpringController))
        scanner.findCandidateComponents("com.thoughtworks.go")
            .collect { Class.forName(it.beanClassName).constructors.first() }
            .collect { it.newInstance(it.parameterTypes.collect { Class type -> mock(type) } as Object[]) } as SparkSpringController[]
    }
}
