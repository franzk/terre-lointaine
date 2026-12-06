package fr.tlne.api.auth;

import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Navigateur simulé : garde les cookies entre les requêtes et, comme le front,
 * renvoie le cookie XSRF-TOKEN en en-tête X-XSRF-TOKEN sur les écritures.
 * Teste donc la vraie chaîne CSRF (pas le raccourci csrf() de spring-security-test).
 */
public final class Browser {

    private final MockMvc mvc;
    private final String ip;
    final Map<String, Cookie> cookies = new LinkedHashMap<>();
    boolean sendCsrfHeader = true;

    public Browser(MockMvc mvc, String ip) {
        this.mvc = mvc;
        this.ip = ip;
    }

    public MvcResult perform(MockHttpServletRequestBuilder request) throws Exception {
        request.header("X-Real-IP", ip);
        if (!cookies.isEmpty()) request.cookie(cookies.values().toArray(Cookie[]::new));
        MvcResult result = mvc.perform(request.with(r -> {
            if (sendCsrfHeader && !HttpMethod.GET.matches(r.getMethod()) && cookies.containsKey("XSRF-TOKEN")) {
                r.addHeader("X-XSRF-TOKEN", cookies.get("XSRF-TOKEN").getValue());
            }
            return r;
        })).andReturn();
        for (Cookie cookie : result.getResponse().getCookies()) {
            if (cookie.getMaxAge() == 0 || cookie.getValue() == null || cookie.getValue().isEmpty()) {
                cookies.remove(cookie.getName());
            } else {
                cookies.put(cookie.getName(), cookie);
            }
        }
        return result;
    }

    public String cookie(String name) {
        Cookie cookie = cookies.get(name);
        return cookie == null ? null : cookie.getValue();
    }
}
