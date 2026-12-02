package com.rapidresq.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.ui.ExtendedModelMap;

class PageControllerTest {

    private final PageController controller = new PageController();

    @Test
    void servesTheApplicationShellForDeepLinks() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/app/incidents/42");
        ExtendedModelMap model = new ExtendedModelMap();

        String view = controller.renderApplication(request, model);

        assertThat(view).isEqualTo("index");
        assertThat(model.getAttribute("view")).isEqualTo("/app/incidents/42");
    }

    @Test
    void servesTheLandingPage() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
        ExtendedModelMap model = new ExtendedModelMap();

        String view = controller.renderApplication(request, model);

        assertThat(view).isEqualTo("index");
        assertThat(model.getAttribute("view")).isEqualTo("/");
    }
}
