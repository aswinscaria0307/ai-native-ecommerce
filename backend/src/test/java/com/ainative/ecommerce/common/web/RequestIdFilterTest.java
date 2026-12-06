package com.ainative.ecommerce.common.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.security.SecurityProperties;
import org.springframework.core.annotation.OrderUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/** research.md R14; tasks.md T018. */
class RequestIdFilterTest {

    private static final String HEADER = "X-Request-Id";
    private static final String MDC_KEY = "requestId";

    private final RequestIdFilter filter = new RequestIdFilter();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    void returnsAValidUuidInTheResponseHeader() throws Exception {
        MockHttpServletResponse response = run(new MockHttpServletRequest(), (req, res) -> { });

        String id = response.getHeader(HEADER);
        assertThat(id).isNotBlank();
        assertThat(UUID.fromString(id).toString()).isEqualTo(id);
    }

    @Test
    void eachRequestGetsADifferentId() throws Exception {
        String first = run(new MockHttpServletRequest(), (req, res) -> { }).getHeader(HEADER);
        String second = run(new MockHttpServletRequest(), (req, res) -> { }).getHeader(HEADER);

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void ignoresAnIncomingRequestId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HEADER, "injected\nvalue");
        AtomicReference<String> idSeenInChain = new AtomicReference<>();

        MockHttpServletResponse response = run(request, (req, res) -> idSeenInChain.set(MDC.get(MDC_KEY)));

        assertThat(response.getHeader(HEADER)).isNotEqualTo("injected\nvalue");
        assertThat(idSeenInChain.get()).isNotEqualTo("injected\nvalue");
        assertThat(UUID.fromString(response.getHeader(HEADER))).isNotNull();
    }

    @Test
    void putsTheIdInTheMdcWhileTheRequestRuns() throws Exception {
        AtomicReference<String> idSeenInChain = new AtomicReference<>();

        MockHttpServletResponse response = run(new MockHttpServletRequest(),
                (req, res) -> idSeenInChain.set(MDC.get(MDC_KEY)));

        assertThat(idSeenInChain.get()).isNotNull().isEqualTo(response.getHeader(HEADER));
    }

    @Test
    void setsTheHeaderBeforeTheChainRuns() throws Exception {
        // A 401 from the security filter chain commits the response inside the chain, so the
        // header must already be set by then.
        AtomicReference<String> headerSeenInChain = new AtomicReference<>();

        MockHttpServletResponse response = run(new MockHttpServletRequest(),
                (req, res) -> headerSeenInChain.set(((MockHttpServletResponse) res).getHeader(HEADER)));

        assertThat(headerSeenInChain.get()).isNotNull().isEqualTo(response.getHeader(HEADER));
    }

    @Test
    void clearsTheMdcEntryAfterTheRequest() throws Exception {
        run(new MockHttpServletRequest(), (req, res) -> { });

        assertThat(MDC.get(MDC_KEY)).isNull();
    }

    @Test
    void clearsTheMdcEntryWhenTheChainThrows() {
        FilterChain failing = (req, res) -> {
            throw new ServletException("boom");
        };

        assertThatThrownBy(() -> run(new MockHttpServletRequest(), failing)).isInstanceOf(ServletException.class);
        assertThat(MDC.get(MDC_KEY)).isNull();
    }

    @Test
    void runsBeforeTheSpringSecurityFilterChain() {
        Integer order = OrderUtils.getOrder(RequestIdFilter.class);

        assertThat(order).isNotNull().isLessThan(SecurityProperties.DEFAULT_FILTER_ORDER);
    }

    private MockHttpServletResponse run(MockHttpServletRequest request, FilterChain chain)
            throws ServletException, IOException {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, chain);
        return response;
    }
}
