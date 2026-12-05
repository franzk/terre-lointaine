package fr.tlne.api.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

/**
 * Règles d'accès de base.
 *
 * <ul>
 *   <li>{@code /api/public/**} : lecture seule, sans compte. Ces endpoints ne lisent que l'instantané publié.</li>
 *   <li>{@code /api/admin/**} : réservé au propriétaire authentifié (session).</li>
 *   <li>Tout le reste est refusé par défaut.</li>
 * </ul>
 *
 * L'authentification du propriétaire (mot de passe + passkey) arrive dans une PR suivante.
 */
@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/public/**").permitAll()
                .requestMatchers("/api/admin/**").authenticated()
                .anyRequest().denyAll())
            .exceptionHandling(ex -> ex.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
            .httpBasic(basic -> basic.disable())
            .formLogin(form -> form.disable());
        return http.build();
    }
}
