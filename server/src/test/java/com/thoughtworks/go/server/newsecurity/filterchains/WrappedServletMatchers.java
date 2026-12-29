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
package com.thoughtworks.go.server.newsecurity.filterchains;

import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequestWrapper;
import javax.servlet.http.HttpServletResponseWrapper;

import static org.mockito.ArgumentMatchers.argThat;

class WrappedServletMatchers {
    static ServletResponse wrap(MockHttpServletResponse response) {
        return argThat(actualResponse -> {
            while (actualResponse instanceof HttpServletResponseWrapper httpServletResponseWrapper) {
                actualResponse = httpServletResponseWrapper.getResponse();
            }

            return actualResponse == response;
        });
    }

    static ServletRequest wrap(MockHttpServletRequest request) {
        return argThat(actualRequest -> {
            while (actualRequest instanceof HttpServletRequestWrapper httpServletRequestWrapper) {
                actualRequest = httpServletRequestWrapper.getRequest();
            }

            return actualRequest == request;
        });
    }
}
