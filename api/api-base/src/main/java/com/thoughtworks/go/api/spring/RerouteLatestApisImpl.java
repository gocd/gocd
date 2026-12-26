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
package com.thoughtworks.go.api.spring;

import com.thoughtworks.go.api.ApiController;
import com.thoughtworks.go.api.ApiVersion;
import com.thoughtworks.go.server.service.support.toggle.FeatureToggleService;
import com.thoughtworks.go.spark.RerouteLatestApis;
import com.thoughtworks.go.spark.spring.RouteEntry;
import com.thoughtworks.go.spark.spring.RouteInformationProvider;
import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import spark.*;

import java.util.*;
import java.util.function.BiFunction;

import static com.thoughtworks.go.api.ApiVersion.LATEST_VERSION_MIMETYPE;

@Component
public class RerouteLatestApisImpl implements RerouteLatestApis {
    private final RouteInformationProvider routeInformationProvider;
    private final FeatureToggleService features;
    private final ListableBeanFactory beanFactory;
    private RouteToggles routeToggles;

    @Autowired
    public RerouteLatestApisImpl(RouteInformationProvider routeInformationProvider, FeatureToggleService features, ListableBeanFactory beanFactory) {
        this.routeInformationProvider = routeInformationProvider;
        this.features = features;
        this.beanFactory = beanFactory;
    }

    // ignore special paths and those that are toggled off
    private boolean shouldIgnore(RouteEntry entry) {
        if (routeToggles.matches(entry)) {
            return !routeToggles.isToggledOn(entry);
        }

        return entry.acceptedType().equals("*/*");
    }

    // ignore feed API paths
    private boolean ignoreFeedApis(String path) {
        return path.toLowerCase().startsWith("/api/feed");
    }

    @Override
    public void registerLatest() {
        List<RouteEntry> routes = routeInformationProvider.getRoutes();
        MultiValueMap<String, ApiVersion> pathToVersionsMap = new LinkedMultiValueMap<>();

        routeToggles = resolveRouteToggles();

        routes.forEach(entry -> {
            if (shouldIgnore(entry) || ignoreFeedApis(entry.path())) {
                return;
            }

            ApiVersion version = Objects.requireNonNull(ApiVersion.parse(entry.acceptedType()), "No api version corresponding to " + entry);
            pathToVersionsMap.add(entry.path(), version);
        });

        List<RouteEntry> latestEntries = new ArrayList<>();
        List<RouteEntry> replacedEntries = new ArrayList<>();

        routes.forEach(routeEntry -> {
            if (shouldIgnore(routeEntry) || ignoreFeedApis(routeEntry.path())) {
                return;
            }

            // get the api versions for this path
            Collection<ApiVersion> apiVersions = pathToVersionsMap.get(routeEntry.path());
            // get the max version supported by this path
            ApiVersion maxVersion = apiVersions.stream().max(Comparator.naturalOrder()).orElseThrow(() -> new IllegalArgumentException("Unable to lookup api version for " + routeEntry));

            // if this route corresponds to the latest version, then also register that route with latest version.
            if (maxVersion.mimeType().equals(routeEntry.acceptedType())) {
                latestEntries.add(routeEntry);
                Service service = routeInformationProvider.getService();
                if (routeEntry.target() instanceof Route) {
                    service.addRoute(routeEntry.httpMethod(), RouteImpl.create(routeEntry.path(), LATEST_VERSION_MIMETYPE, (Route) routeEntry.target()));
                } else if (routeEntry.target() instanceof Filter) {
                    service.addFilter(routeEntry.httpMethod(), new FilterImpl(routeEntry.path(), LATEST_VERSION_MIMETYPE, (Filter) routeEntry.target()) {
                        @Override
                        public void handle(Request request, Response response) throws Exception {
                            ((Filter) routeEntry.target()).handle(request, response);
                        }
                    });
                } else {
                    throw new IllegalArgumentException("Unexpected target type " + routeEntry.target().getClass());
                }
            } else {
                replacedEntries.add(routeEntry);
            }

        });
        verifyNoRoutesLostFilters(latestEntries, replacedEntries);
        routeInformationProvider.cacheRouteInformation();
    }

    /**
     * Versions are compared per path, so a wildcard filter can be replaced by that of a newer API without its own routes being replaced.
     */
    private void verifyNoRoutesLostFilters(List<RouteEntry> latestEntries, List<RouteEntry> replacedEntries) {
        replacedEntries.stream()
            .filter(entry -> entry.target() instanceof Filter)
            .filter(filter -> !isReplacedBySameCommonFilter(filter, latestEntries))
            .forEach(filter -> latestEntries.stream()
                .filter(entry -> entry.target() instanceof Route)
                .filter(route -> isWildcardFilterFor(filter, route))
                .findFirst()
                .ifPresent(route -> {
                    throw new IllegalStateException("Filter on [%s] for [%s] would not apply to [%s] when no version is requested, as a newer API has filters on the same path. Register the filter on the exact path of the route instead."
                        .formatted(filter.path(), filter.acceptedType(), route.path()));
                }));
    }

    private boolean isWildcardFilterFor(RouteEntry filter, RouteEntry route) {
        return filter.acceptedType().equals(route.acceptedType())
            && filter.path().endsWith("/*")
            && route.path().startsWith(filter.path().substring(0, filter.path().length() - 1));
    }

    private boolean isReplacedBySameCommonFilter(RouteEntry filter, List<RouteEntry> latestEntries) {
        return filter.unwrappedTarget() instanceof ApiController.CommonFilter
            && latestEntries.stream().anyMatch(filter::hasSamePathAndTargetType);
    }

    private RouteToggles resolveRouteToggles() {
        return new RouteToggles(beanFactory.getBeansWithAnnotation(ToggleRegisterLatest.class).values()
            .stream()
            .reduce(new ArrayList<>(), (BiFunction<List<RouteToggle>, Object, List<RouteToggle>>) (all, o) -> {
                for (ToggleRegisterLatest meta : o.getClass().getAnnotationsByType(ToggleRegisterLatest.class)) {
                    all.add(new RouteToggle(meta.controllerPath(), meta.apiVersion(), meta.as(), meta.includeDescendants()));
                }
                return all;
            }, (l, r) -> r) /* ignored, not parallel */,
            features);
    }
}
