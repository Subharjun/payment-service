package com.subharjun.paymentservice.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;

/**
 * HTTP Basic over a stateless API.
 *
 * <p>Deliberately simple so the pipeline is the focus. A real payments service would use OAuth2 /
 * JWT with short-lived tokens and mTLS between services — see {@code docs/ARCHITECTURE.md}. What
 * matters here and transfers directly: credentials are never hardcoded, passwords are BCrypt-hashed
 * rather than stored in plain text, and production refuses to boot without the secrets supplied by
 * the environment.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final String apiUsername;
    private final String apiPassword;
    private final String opsUsername;
    private final String opsPassword;

    public SecurityConfig(
            @Value("${payments.security.api-user.username}") String apiUsername,
            @Value("${payments.security.api-user.password}") String apiPassword,
            @Value("${payments.security.ops-user.username}") String opsUsername,
            @Value("${payments.security.ops-user.password}") String opsPassword) {
        this.apiUsername = apiUsername;
        this.apiPassword = apiPassword;
        this.opsUsername = opsUsername;
        this.opsPassword = opsPassword;
    }

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                // Safe to disable here, and only here: this API is stateless and authenticates with
                // an Authorization header, not a cookie. CSRF requires the browser to attach
                // credentials automatically, which never happens without cookies or session auth.
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Kubernetes probes must reach these without credentials.
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info")
                        .permitAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                        .permitAll()
                        // Everything else on actuator (metrics, env, loggers) is operator-only:
                        // those endpoints leak configuration and internal topology.
                        .requestMatchers("/actuator/**")
                        .hasRole("OPS")
                        .anyRequest()
                        .authenticated())
                .httpBasic(Customizer.withDefaults())
                .build();
    }

    @Bean
    UserDetailsService userDetailsService(PasswordEncoder passwordEncoder) {
        return new InMemoryUserDetailsManager(
                User.withUsername(apiUsername)
                        .password(passwordEncoder.encode(apiPassword))
                        .roles("API")
                        .build(),
                User.withUsername(opsUsername)
                        .password(passwordEncoder.encode(opsPassword))
                        .roles("OPS", "API")
                        .build());
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
