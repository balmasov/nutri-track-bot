package com.nutritrack.bot.appapi;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ClientIpTest {

    @Test
    void behindTheLocalProxyTheLastForwardedAddressIsTheClient() {
        // Caddy appends the address it saw; anything before it was sent by the client and proves nothing
        assertThat(ClientIp.resolve("172.18.0.5", "203.0.113.7")).isEqualTo("203.0.113.7");
        assertThat(ClientIp.resolve("172.18.0.5", "1.2.3.4, 198.51.100.9")).isEqualTo("198.51.100.9");
        assertThat(ClientIp.resolve("127.0.0.1", "2001:db8::1")).isEqualTo("2001:db8::1");
        assertThat(ClientIp.resolve("::1", "203.0.113.7")).isEqualTo("203.0.113.7");
        assertThat(ClientIp.resolve("fd00::5", "203.0.113.7")).isEqualTo("203.0.113.7");
    }

    @Test
    void aDirectClientCannotChooseItsAddress() {
        assertThat(ClientIp.resolve("203.0.113.7", "10.0.0.1")).isEqualTo("203.0.113.7");
        assertThat(ClientIp.resolve("2001:db8::9", "10.0.0.1")).isEqualTo("2001:db8::9");
    }

    @Test
    void aBrokenHeaderFallsBackToThePeer() {
        assertThat(ClientIp.resolve("172.18.0.5", null)).isEqualTo("172.18.0.5");
        assertThat(ClientIp.resolve("172.18.0.5", "unknown")).isEqualTo("172.18.0.5");
        assertThat(ClientIp.resolve("172.18.0.5", "example.com")).isEqualTo("172.18.0.5");
        assertThat(ClientIp.resolve("172.18.0.5", "999.1.1.1")).isEqualTo("172.18.0.5");
        assertThat(ClientIp.resolve(null, null)).isEqualTo("unknown");
    }

    @Test
    void keyIsTheAddressForIpv4AndTheSlash64ForIpv6() {
        assertThat(ClientIp.key("203.0.113.7")).isEqualTo("203.0.113.7");
        assertThat(ClientIp.key("2001:db8:1:2:aaaa:bbbb:cccc:dddd")).isEqualTo("20010db800010002/64");
        // another address of the same network: the same budget
        assertThat(ClientIp.key("2001:db8:1:2::1")).isEqualTo(ClientIp.key("2001:db8:1:2:aaaa:bbbb:cccc:dddd"));
        assertThat(ClientIp.key("2001:db8:1:3::1")).isNotEqualTo(ClientIp.key("2001:db8:1:2::1"));
        assertThat(ClientIp.key("unknown")).isEqualTo("unknown");
    }

    @Test
    void localProxyMeansLoopbackOrPrivateNetwork() {
        assertThat(ClientIp.isLocalProxy("127.0.0.1")).isTrue();
        assertThat(ClientIp.isLocalProxy("10.1.2.3")).isTrue();
        assertThat(ClientIp.isLocalProxy("192.168.1.10")).isTrue();
        assertThat(ClientIp.isLocalProxy("172.18.0.5")).isTrue();
        assertThat(ClientIp.isLocalProxy("8.8.8.8")).isFalse();
        assertThat(ClientIp.isLocalProxy("2001:db8::1")).isFalse();
        assertThat(ClientIp.isLocalProxy("not-an-address")).isFalse();
        assertThat(ClientIp.isLocalProxy(null)).isFalse();
    }
}
