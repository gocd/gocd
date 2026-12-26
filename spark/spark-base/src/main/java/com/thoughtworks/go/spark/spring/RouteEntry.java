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

package com.thoughtworks.go.spark.spring;

import spark.route.HttpMethod;
import spark.utils.Wrapper;

import java.util.EnumSet;

import static spark.route.HttpMethod.*;

public record RouteEntry(HttpMethod httpMethod, String path, String acceptedType, Object target) {
    private final static EnumSet<HttpMethod> METHODS = EnumSet.of(get, post, put, patch, delete, trace);

    public boolean isAPI() {
        return METHODS.contains(httpMethod)
            && acceptedType != null
            && acceptedType.startsWith("application/vnd.go.cd");
    }

    public Object unwrappedTarget() {
        return target instanceof Wrapper wrapper ? wrapper.delegate() : target;
    }

    public boolean hasSamePathAndTargetType(RouteEntry other) {
        return path.equals(other.path) && unwrappedTarget().getClass() == other.unwrappedTarget().getClass();
    }
}
