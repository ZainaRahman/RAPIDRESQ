package com.rapidresq.common.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.http.HttpServletResponse;

class MetricsScrapeTokenFilterTest {

    private static final String TOKEN = "test-scrape-token";

    @Test
    void allowsLocalDevelopmentScrapeWithoutToken() throws Exception {
        MockHttpServletResponse response = invoke(new MetricsScrapeTokenFilter("", true), null);

        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    }

    @Test
    void rejectsProductionScrapeWhenTokenIsMissing() throws Exception {
        MockHttpServletResponse response = invoke(new MetricsScrapeTokenFilter(TOKEN, false), null);

        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
        assertEquals("Bearer", response.getHeader("WWW-Authenticate"));
    }

    @Test
    void rejectsProductionScrapeWhenTokenIsNotConfigured() throws Exception {
        MockHttpServletResponse response = invoke(new MetricsScrapeTokenFilter("", false), null);

        assertEquals(HttpServletResponse.SC_UNAUTHORIZED, response.getStatus());
    }

    @Test
    void allowsProductionScrapeWithMatchingBearerToken() throws Exception {
        MockHttpServletResponse response = invoke(new MetricsScrapeTokenFilter(TOKEN, false), "Bearer " + TOKEN);

        assertEquals(HttpServletResponse.SC_OK, response.getStatus());
    }

    @Test
    void doesNotFilterOtherPaths() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/health");
        request.setServletPath("/actuator/health");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        new MetricsScrapeTokenFilter(TOKEN, false).doFilter(request, response, chain);

        assertNotNull(chain.getRequest());
        assertNull(response.getHeader("WWW-Authenticate"));
    }

    private static MockHttpServletResponse invoke(MetricsScrapeTokenFilter filter, String authorization)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/actuator/prometheus");
        request.setServletPath("/actuator/prometheus");
        if (authorization != null) {
            request.addHeader("Authorization", authorization);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        if (response.getStatus() == HttpServletResponse.SC_OK) {
            assertNotNull(chain.getRequest());
        } else {
            assertNull(chain.getRequest());
        }
        return response;
    }
}
