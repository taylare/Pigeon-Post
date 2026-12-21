package com.pigeonpost.security;

import com.pigeonpost.config.PigeonPostProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Stateless API key security. Everything except the health probe and the public demo and
 * documentation page (a static file) needs the key.
 * CSRF protection is off because there are no browser sessions or cookies to forge.
 */
@Configuration
public class SecurityConfig
{
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, PigeonPostProperties properties)
        throws Exception
    {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(requests -> requests
                .requestMatchers("/actuator/health/**").permitAll()
                // The demo, docs and dashboard pages are plain static files with no data in them.
                // The dashboard asks for the API key itself and every call it makes is checked as usual.
                .requestMatchers(HttpMethod.GET, "/", "/index.html", "/dashboard.html", "/favicon.svg").permitAll()
                .anyRequest().authenticated())
            .exceptionHandling(errors -> errors
                .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
            .addFilterBefore(
                new ApiKeyAuthFilter(properties.apiKey()),
                UsernamePasswordAuthenticationFilter.class
            );

        return http.build();
    }
}
