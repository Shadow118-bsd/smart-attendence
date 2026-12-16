package com.smartattendance.shared.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.smartattendance.shared.ApiEnvelope;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Production Spring Security configuration (Deny-by-Default, Stateless JWT, BCrypt).
 * Implements: REQ-ATZ-01, REQ-SEC-01.
 */
@Configuration
@EnableMethodSecurity
@Profile("!dev-stub")
public class SecurityConfig {

    @Bean
    SecurityFilterChain apiSecurityFilterChain(
            HttpSecurity http,
            JwtTokenProvider jwtTokenProvider,
            ObjectMapper objectMapper
    ) throws Exception {
        JwtAuthenticationFilter jwtFilter = new JwtAuthenticationFilter(jwtTokenProvider);
        return http
                .cors(Customizer.withDefaults())
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.POST,
                                "/api/v1/auth/login",
                                "/api/v1/auth/refresh",
                                "/api/v1/auth/join-by-code",
                                "/api/v1/organizations/onboarding"
                        ).permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        // Maker-Checker Payroll HTTP RBAC (ADMIN = IT/Ops không xử lý tài chính/lương)
                        .requestMatchers(HttpMethod.POST, "/api/v1/payroll/runs", "/api/v1/payroll/runs/*/pay")
                        .hasAnyRole("OWNER", "ACCOUNTANT")
                        .requestMatchers(HttpMethod.PUT, "/api/v1/payroll/policies/*")
                        .hasAnyRole("OWNER", "ACCOUNTANT")
                        .requestMatchers(HttpMethod.POST, "/api/v1/payroll/runs/preview")
                        .hasAnyRole("OWNER", "HR", "ACCOUNTANT", "MANAGER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/payroll/runs", "/api/v1/payroll/reports")
                        .hasAnyRole("OWNER", "HR", "ACCOUNTANT", "MANAGER")
                        .anyRequest().authenticated()
                )
                .exceptionHandling(eh -> eh
                        .authenticationEntryPoint((req, res, ex) -> writeError(
                                res, objectMapper, HttpServletResponse.SC_UNAUTHORIZED,
                                "AUTH_TOKEN_EXPIRED", "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
                        ))
                        .accessDeniedHandler((req, res, ex) -> writeError(
                                res, objectMapper, HttpServletResponse.SC_FORBIDDEN,
                                "FORBIDDEN", "Tài khoản không có quyền thực hiện thao tác này."
                        ))
                )
                .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(10);
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of("http://localhost:3000", "http://127.0.0.1:3000"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    private void writeError(HttpServletResponse res, ObjectMapper objectMapper, int status, String code, String message)
            throws java.io.IOException {
        res.setStatus(status);
        res.setCharacterEncoding(StandardCharsets.UTF_8.name());
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        ApiEnvelope<Void> body = ApiEnvelope.fail(code, message, false, Map.of(), "live");
        res.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
