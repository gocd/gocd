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
package com.thoughtworks.go.plugin.access.notification;

import org.jetbrains.annotations.TestOnly;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

@Component
public class NotificationPluginRegistry {
    private final Map<String, Set<String>> notificationNameToPluginsInterestedMap = new ConcurrentHashMap<>();
    private final Set<String> notificationPlugins = new CopyOnWriteArraySet<>();

    public void registerPluginInterests(String pluginId, List<String> notificationNames) {
        if (notificationNames != null && !notificationNames.isEmpty()) {
            for (String notificationName : notificationNames) {
                addToMap(notificationName, pluginId);
            }
        }
    }

    private void addToMap(String notificationName, String pluginId) {
        notificationNameToPluginsInterestedMap.computeIfAbsent(notificationName, k -> new CopyOnWriteArraySet<>()).add(pluginId);
    }

    public void removePluginInterests(String pluginId) {
        for (Set<String> pluginsInterested : notificationNameToPluginsInterestedMap.values()) {
            pluginsInterested.remove(pluginId);
        }
    }

    public boolean isAnyPluginInterestedIn(String notificationName) {
        return !getPluginsInterestedIn(notificationName).isEmpty();
    }

    public Set<String> getPluginsInterestedIn(String notificationName) {
        return notificationNameToPluginsInterestedMap.getOrDefault(notificationName, Set.of());
    }

    public Set<String> getPluginInterests(String pluginId) {
        Set<String> pluginInterests = new HashSet<>();
        notificationNameToPluginsInterestedMap.forEach((notificationName, pluginsInterested) -> {
            if (pluginsInterested.contains(pluginId)) {
                pluginInterests.add(notificationName);
            }
        });
        return pluginInterests;
    }

    @TestOnly
    public void clear() {
        notificationNameToPluginsInterestedMap.clear();
        notificationPlugins.clear();
    }

    public void registerPlugin(String pluginId) {
        notificationPlugins.add(pluginId);
    }

    public void deregisterPlugin(String pluginId) {
        notificationPlugins.remove(pluginId);
    }

    public Set<String> getNotificationPlugins() {
        return notificationPlugins;
    }
}
