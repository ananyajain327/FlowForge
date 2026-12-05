package com.flowforge.common.util;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.*;

class ClientIpResolverTest {

    @Test
    void usesRemoteAddrWhenPeerNotTrusted() {
        ClientIpResolver resolver = new ClientIpResolver("127.0.0.1,::1");
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("203.0.113.50");
        req.addHeader("X-Forwarded-For", "198.51.100.23");

        assertEquals("203.0.113.50", resolver.resolve(req));
    }

    @Test
    void usesForwardedForWhenPeerIsTrustedProxy() {
        ClientIpResolver resolver = new ClientIpResolver("127.0.0.1,::1,10.0.0.0/8");
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("10.1.2.3");
        req.addHeader("X-Forwarded-For", "198.51.100.23, 10.1.2.3");

        assertEquals("198.51.100.23", resolver.resolve(req));
    }

    @Test
    void fallsBackToRemoteAddrWhenForwardedInvalid() {
        ClientIpResolver resolver = new ClientIpResolver("127.0.0.1,::1");
        MockHttpServletRequest req = new MockHttpServletRequest();
        req.setRemoteAddr("127.0.0.1");
        req.addHeader("X-Forwarded-For", "garbage");

        assertEquals("127.0.0.1", resolver.resolve(req));
    }
}
