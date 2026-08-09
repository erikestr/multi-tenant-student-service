package dev.erikestr.security.security.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import dev.erikestr.security.jwt.JwtAuthenticationFilter;
import dev.erikestr.security.security.handler.CustomAccessDeniedHandler;
import dev.erikestr.security.security.handler.CustomAuthenticationEntryPoint;
import dev.erikestr.security.security.user.model.Role;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity // Enables @PreAuthorize("hasRole('ADMIN')") on controller methods
public class SecurityConfig {

        private final AuthenticationProvider authenticationProvider;
        private final CustomAuthenticationEntryPoint authenticationEntryPoint;
        private final CustomAccessDeniedHandler accessDeniedHandler;
        private final JwtAuthenticationFilter jwtAuthenticationFilter;

        public SecurityConfig(
                        AuthenticationProvider authenticationProvider,
                        CustomAuthenticationEntryPoint authenticationEntryPoint,
                        CustomAccessDeniedHandler accessDeniedHandler,
                        JwtAuthenticationFilter jwtAuthenticationFilter) {
                this.authenticationProvider = authenticationProvider;
                this.authenticationEntryPoint = authenticationEntryPoint;
                this.accessDeniedHandler = accessDeniedHandler;
                this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        }

        @Bean
        SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {

                return http
                                // Disable CSRF for stateless REST APIs
                                .csrf(AbstractHttpConfigurer::disable)

                                // Configure Http Request Permissions.
                                // Rules are evaluated IN ORDER and the FIRST match wins,
                                // so the most specific rules must come first.
                                .authorizeHttpRequests(auth -> auth

                                                // Public access
                                                .requestMatchers(HttpMethod.GET, "/").permitAll()

                                                // Public endpoints (Auth, Documentation, Health checks)
                                                .requestMatchers("/api/v1/auth/**").permitAll()

                                                // Students: every method, including GET, requires ROLE_ADMIN
                                                .requestMatchers("/api/v1/students/**").hasRole(Role.ADMIN.name())

                                                // Anything not listed above requires authentication.
                                                // Deny-by-default: a new endpoint is protected until proven otherwise.
                                                .anyRequest().authenticated())

                                // Use the default login
                                // .formLogin(Customizer.withDefaults())

                                // HTTP Basic Authentication for testing/APIs
                                // .httpBasic(Customizer.withDefaults()) // removed after implementng jwt

                                // Register the Jwt filter BEFORE the standard username/password filter
                                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)

                                // Set Session Management to Stateless (No HTTP Sessions)
                                .sessionManagement(session -> session
                                                .sessionCreationPolicy(SessionCreationPolicy.STATELESS))

                                // Register AuthenticationProvider
                                .authenticationProvider(authenticationProvider)

                                // Exception managers
                                .exceptionHandling(exceptions -> exceptions
                                                .authenticationEntryPoint(authenticationEntryPoint) // 401
                                                .accessDeniedHandler(accessDeniedHandler)) // 403

                                .build();
        }
}
