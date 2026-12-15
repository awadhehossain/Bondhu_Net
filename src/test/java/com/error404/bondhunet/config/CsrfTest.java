package com.error404.bondhunet.config;

import jakarta.servlet.DispatcherType;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** CSRF: a POST without this session's token is refused. */
class CsrfTest {

    private final CsrfInterceptor interceptor = new CsrfInterceptor();
    private final CsrfFormFields formFields = new CsrfFormFields();

    @Test
    void tokenStaysTheSameForOneSessionAndDiffersBetweenSessions() {
        MockHttpServletRequest first = new MockHttpServletRequest("GET", "/app");
        String token = CsrfTokens.tokenFor(first);
        assertEquals(token, CsrfTokens.tokenFor(first));
        assertTrue(token.length() >= 40);

        MockHttpServletRequest other = new MockHttpServletRequest("GET", "/app");
        assertNotEquals(token, CsrfTokens.tokenFor(other));
    }

    @Test
    void getRequestsNeedNoToken() throws Exception {
        assertTrue(interceptor.preHandle(new MockHttpServletRequest("GET", "/app"), new MockHttpServletResponse(), null));
    }

    @Test
    void postWithoutTokenGets403() throws Exception {
        MockHttpServletRequest page = new MockHttpServletRequest("GET", "/app");
        CsrfTokens.tokenFor(page);

        MockHttpServletRequest post = new MockHttpServletRequest("POST", "/app/messages");
        post.setSession(page.getSession());
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(post, response, null));
        assertEquals(403, response.getStatus());
    }

    @Test
    void postWithWrongTokenGets403Json() throws Exception {
        MockHttpServletRequest page = new MockHttpServletRequest("GET", "/app");
        CsrfTokens.tokenFor(page);

        MockHttpServletRequest post = new MockHttpServletRequest("POST", "/api/theme");
        post.setSession(page.getSession());
        post.addHeader(SessionKeys.CSRF_HEADER, "made-up-token");
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(post, response, null));
        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("csrf"));
    }

    @Test
    void postWithTheSessionsTokenPasses() throws Exception {
        MockHttpServletRequest page = new MockHttpServletRequest("GET", "/app");
        String token = CsrfTokens.tokenFor(page);

        MockHttpServletRequest form = new MockHttpServletRequest("POST", "/app/messages");
        form.setSession(page.getSession());
        form.setParameter(SessionKeys.CSRF_PARAM, token);
        assertTrue(interceptor.preHandle(form, new MockHttpServletResponse(), null));

        MockHttpServletRequest fetch = new MockHttpServletRequest("POST", "/api/theme");
        fetch.setSession(page.getSession());
        fetch.addHeader(SessionKeys.CSRF_HEADER, token);
        assertTrue(interceptor.preHandle(fetch, new MockHttpServletResponse(), null));
    }

    @Test
    void errorPagesAreNotCheckedAgain() throws Exception {
        MockHttpServletRequest error = new MockHttpServletRequest("POST", "/error");
        error.setDispatcherType(DispatcherType.ERROR);
        assertTrue(interceptor.preHandle(error, new MockHttpServletResponse(), null));
    }

    @Test
    void postFormsGetTheHiddenFieldButGetFormsDoNot() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/users");

        formFields.processAction(request, "/admin/users", "get");
        assertTrue(formFields.getExtraHiddenFields(request).isEmpty());

        formFields.processAction(request, "/admin/users/5/block", "post");
        Map<String, String> fields = formFields.getExtraHiddenFields(request);
        assertEquals(CsrfTokens.tokenFor(request), fields.get(SessionKeys.CSRF_PARAM));
    }
}
