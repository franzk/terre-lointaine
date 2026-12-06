package fr.tlne.api.config;

import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;

/**
 * Cookie de session TL_SESSION, déclaré explicitement : la configuration automatique de Spring Boot
 * (server.servlet.session.cookie.*) ne s'applique qu'avec un serveur embarqué, pas dans les tests MockMvc.
 *
 * <p>HttpOnly, Secure (l'API ne voit pas le HTTPS de ka-proxy), SameSite=Lax. Le cookie survit à la
 * fermeture du navigateur ; l'expiration réelle (30 jours sans usage) est côté serveur (spring.session.timeout).
 */
@Configuration
public class SessionConfig {

    public static final String SESSION_COOKIE = "TL_SESSION";
    static final Duration COOKIE_MAX_AGE = Duration.ofDays(400);

    @Bean
    CookieSerializer cookieSerializer(@Value("${server.servlet.session.cookie.secure:true}") boolean secure) {
        DefaultCookieSerializer serializer = new DefaultCookieSerializer();
        serializer.setCookieName(SESSION_COOKIE);
        serializer.setCookiePath("/");
        serializer.setUseHttpOnlyCookie(true);
        serializer.setUseSecureCookie(secure);
        serializer.setSameSite("Lax");
        serializer.setCookieMaxAge((int) COOKIE_MAX_AGE.toSeconds());
        return serializer;
    }
}
