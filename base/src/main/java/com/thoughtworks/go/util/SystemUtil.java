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
package com.thoughtworks.go.util;

import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.function.Supplier;

public class SystemUtil {
    private static final Logger LOG = LoggerFactory.getLogger(SystemUtil.class);

    private static final Supplier<List<InetAddress>> localAddresses = FunctionalUtils.memoize(() -> {
        try {
            return NetworkInterface.networkInterfaces().flatMap(NetworkInterface::inetAddresses).toList();
        } catch (SocketException e) {
            throw new RuntimeException("Could not retrieve local network interfaces", e);
        }
    });
    private static final Supplier<Optional<String>> resolvedHostName = FunctionalUtils.memoize(() -> {
        try {
            return Optional.of(InetAddress.getLocalHost().getHostName());
        } catch (UnknownHostException e) {
            LOG.warn("Unable to resolve hostname: {}", e.getMessage());
            return Optional.empty();
        }
    });
    private static final Supplier<String> hostNameOrRandom = FunctionalUtils.memoize(() -> resolvedHostName.get()
        .orElseGet(() -> "unknown-host-" + Math.abs(new Random(System.currentTimeMillis()).nextInt()) % 1000));

    public static String getLocalhostName() {
        return resolvedHostName.get().orElseThrow(() -> new RuntimeException("Unable to resolve hostname"));
    }

    public static String getLocalhostNameOrRandomNameIfNotFound() {
        return hostNameOrRandom.get();
    }

    /**
     * @return a non-loopback address of this host suitable for display, preferring IPv4 over (non link-local) IPv6, or
     * {@code unknown} if there is none
     */
    public static String getFirstLocalNonLoopbackIpAddress() {
        return firstNonLoopbackIpAddress(localAddresses.get());
    }

    static String firstNonLoopbackIpAddress(List<InetAddress> addresses) {
        return addresses.stream()
            .filter(address -> !address.isLoopbackAddress() && !address.isLinkLocalAddress())
            .min(Comparator.comparing((InetAddress address) -> address instanceof Inet6Address).thenComparing(InetAddress::getHostAddress))
            .map(address -> address.getHostAddress().replaceFirst("%.*", ""))
            .orElse("unknown");
    }

    /**
     * @return whether the given IP address literal is an address of this host
     */
    public static boolean isLocalhost(String ipAddress) {
        try {
            InetAddress address = InetAddress.getByName(ipAddress);
            return address.isLoopbackAddress() || localAddresses.get().contains(address);
        } catch (UnknownHostException e) {
            return false;
        }
    }

    public static boolean isLocalhostReachable(int port) {
        return reachable(null, port);
    }

    @SuppressWarnings("try")
    public static boolean reachable(String name, int port) {
        try (Socket ignored = new Socket(InetAddress.getByName(name), port)) {
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static String currentWorkingDirectory() {
        String location;
        File file = new File(".");
        try {
            location = file.getCanonicalPath();
        } catch (IOException e) {
            location = file.getAbsolutePath();
        }
        return location;

    }

    public static int getIntProperty(String propertyName, int defaultValue) {
        try {
            return Integer.parseInt(System.getProperty(propertyName));
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    public static String getClientIp(String serviceUrl) {
        try {
            URL url = URI.create(serviceUrl).toURL();
            try (Socket socket = new Socket(url.getHost(), url.getPort() == -1 ? url.getDefaultPort() : url.getPort())) {
                return socket.getLocalAddress().getHostAddress();
            }
        } catch (Exception e) {
            return SystemUtil.getFirstLocalNonLoopbackIpAddress();
        }
    }

    /**
     * @return whether the two strings are equal when compared in a secure (non-timing attackable) way.
     * This is useful for comparing passwords and other sensitive information.
     */
    public static boolean equalsSecure(@NotNull String left, @NotNull String right) {
        return equalsSecure(left.getBytes(StandardCharsets.UTF_8), right.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * @return whether the two byte arrays are equal when compared in a secure (non-timing attackable) way.
     * This is useful for comparing passwords and other sensitive information.
     */
    public static boolean equalsSecure(byte[] left, byte[] right) {
        // to avoid timing attacks. See https://security.stackexchange.com/a/83670
        return MessageDigest.isEqual(left, right);
    }
}
