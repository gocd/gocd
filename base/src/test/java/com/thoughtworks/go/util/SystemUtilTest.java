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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

public class SystemUtilTest {
    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "127.0.1.1", "::1", "0:0:0:0:0:0:0:1", "[0:0:0:0:0:0:0:1]"})
    public void shouldDetermineLoopbackAddressesAreLocal(String address) {
        assertThat(SystemUtil.isLocalhost(address)).isTrue();
    }

    @Test
    public void shouldPreferLowestNonLoopbackIpv4Address() throws UnknownHostException {
        assertThat(SystemUtil.firstNonLoopbackIpAddress(addresses("::1", "127.0.0.1", "2001:db8::1", "192.168.1.20", "10.1.2.3")))
            .isEqualTo("10.1.2.3");
    }

    @Test
    public void shouldFallBackToNonLinkLocalIpv6AddressWithoutScope() throws UnknownHostException {
        List<InetAddress> addresses = List.of(
            InetAddress.getByName("::1"),
            Inet6Address.getByAddress(null, InetAddress.getByName("fe80::1").getAddress(), 1),
            Inet6Address.getByAddress(null, InetAddress.getByName("2001:db8::1").getAddress(), 1));

        assertThat(SystemUtil.firstNonLoopbackIpAddress(addresses)).isEqualTo("2001:db8:0:0:0:0:0:1");
    }

    @Test
    public void shouldBeUnknownWhenNoNonLoopbackIpAddress() throws UnknownHostException {
        assertThat(SystemUtil.firstNonLoopbackIpAddress(addresses("127.0.0.1", "::1", "fe80::1"))).isEqualTo("unknown");
    }

    private static List<InetAddress> addresses(String... addresses) throws UnknownHostException {
        List<InetAddress> result = new ArrayList<>();
        for (String address : addresses) {
            result.add(InetAddress.getByName(address));
        }
        return result;
    }

    @Test
    public void shouldDetermineNonLoopbackInterfaceAddressesAreLocal() {
        assertThat(SystemUtil.isLocalhost(SystemUtil.getFirstLocalNonLoopbackIpAddress())).isTrue();
    }

    @Test
    public void shouldDetermineIfAddressIsLocal() throws UnknownHostException {
        InetAddress local;

        try {
            local = InetAddress.getLocalHost();
        } catch (UnknownHostException e) {
            local = InetAddress.getByName("localhost");
        }

        assertThat(SystemUtil.isLocalhost(local.getHostAddress()))
            .describedAs("Localhost (" + local.getHostName() + ") should be a local address.")
            .isTrue();
    }

    @Test
    public void shouldReturnFalseIfAddressIsNotLocal() {
        String hostName = "hostThatNeverExists";
        assertThat(SystemUtil.isLocalhost("8.8.8.8"))
            .describedAs("Localhost (" + hostName + ") should not be a local address.")
            .isFalse();
    }

    @Test
    public void shouldReturnFalseIfPortIsNotReachableOnLocalhost() {
        assertThat(SystemUtil.isLocalhostReachable(9876)).isFalse();
    }
}
