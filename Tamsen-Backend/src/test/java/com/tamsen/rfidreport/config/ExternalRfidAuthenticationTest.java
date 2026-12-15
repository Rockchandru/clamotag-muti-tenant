package com.tamsen.rfidreport.config;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Date;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ExternalRfidAuthenticationTest {
    private final JwtUtil jwtUtil = new JwtUtil("a-long-enough-test-secret-key-for-hs256-signatures", 900000);
    private final TenantScopeResolver tenantResolver = mock(TenantScopeResolver.class);
    private final JwtAuthFilter filter = new JwtAuthFilter(jwtUtil, tenantResolver);

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    private String externalToken() {
        return Jwts.builder().setSubject("client-id").setIssuer("https://www.tamsen.in")
                .setAudience("tamsen-api").claim("client_name", "External Client")
                .claim("scope", "data:read").claim("grant_type", "client_credentials")
                .setIssuedAt(new Date()).setExpiration(new Date(System.currentTimeMillis() + 900000))
                .signWith(jwtUtil.getSecretKey(), SignatureAlgorithm.HS256).compact();
    }

    @Test
    void legacyClientTokenAuthenticatesOnlyExternalGetWithoutTenantResolution() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/rfid-records");
        request.setServletPath("/api/rfid-records");
        request.addHeader("Authorization", "Bearer " + externalToken());
        request.setParameter("fromDate", "2026-03-29");
        request.setParameter("toDate", "2026-03-29");
        request.setParameter("page", "0");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
            var authentication = SecurityContextHolder.getContext().getAuthentication();
            assertEquals("External Client", authentication.getPrincipal());
            assertEquals("ROLE_API_DATA:READ", authentication.getAuthorities().iterator().next().getAuthority());
            assertEquals("data:read", ((Map<?, ?>) authentication.getDetails()).get("scope"));
            assertNull(TenantContext.getTenantScope());
        };

        filter.doFilter(request, response, chain);
        assertEquals(200, response.getStatus());
        verifyNoInteractions(tenantResolver);
    }

    @Test
    void invalidTokenIsRejected() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/rfid-records");
        request.setServletPath("/api/rfid-records");
        request.addHeader("Authorization", "Bearer invalid-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);
        assertEquals(401, response.getStatus());
        verifyNoInteractions(chain, tenantResolver);
    }

    @Test
    void expiredClientTokenIsRejected() throws Exception {
        String expired = Jwts.builder().setSubject("client-id")
                .setIssuer("https://www.tamsen.in").setAudience("tamsen-api")
                .claim("client_name", "External Client").claim("scope", "data:read")
                .claim("grant_type", "client_credentials")
                .setIssuedAt(new Date(System.currentTimeMillis() - 180000))
                .setExpiration(new Date(System.currentTimeMillis() - 120000))
                .signWith(jwtUtil.getSecretKey(), SignatureAlgorithm.HS256).compact();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/rfid-records");
        request.setServletPath("/api/rfid-records");
        request.addHeader("Authorization", "Bearer " + expired);
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);
        assertEquals(401, response.getStatus());
        verifyNoInteractions(chain, tenantResolver);
    }

    @Test
    void externalTokenDoesNotBypassInternalTenantResolution() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/tenants");
        request.setServletPath("/api/tenants");
        request.addHeader("Authorization", "Bearer " + externalToken());
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);
        when(tenantResolver.resolve(anyString(), isNull(), isNull(), isNull()))
                .thenThrow(new SecurityException("Tenant-bound account is missing a valid clientCode"));

        filter.doFilter(request, response, chain);
        assertEquals(403, response.getStatus());
        verifyNoInteractions(chain);
        verify(tenantResolver).resolve(eq("USER"), isNull(), isNull(), isNull());
    }
}
