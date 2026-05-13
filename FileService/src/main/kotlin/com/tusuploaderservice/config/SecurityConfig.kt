package com.tusuploaderservice.config

import com.tusuploaderservice.security.KeycloakAuthoritiesMapper
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter
import org.springframework.security.web.SecurityFilterChain
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource

@EnableWebSecurity
@Configuration
@EnableMethodSecurity
class SecurityConfig(
    private val keycloakAuthoritiesMapper: KeycloakAuthoritiesMapper
) {
    private fun jwtAuthenticationConverter(): JwtAuthenticationConverter {
        val converter = JwtAuthenticationConverter()
        converter.setJwtGrantedAuthoritiesConverter(keycloakAuthoritiesMapper)
        return converter
    }
    @Bean
    fun securityFilterChain(httpSecurity: HttpSecurity): SecurityFilterChain {
        return httpSecurity
            .authorizeHttpRequests { authorize ->
                authorize.requestMatchers("/api/files/actuator/**").permitAll()
                authorize.requestMatchers("/actuator/**").permitAll()
                authorize.requestMatchers("/swagger-ui/**", "/v3/api-docs/**", "/swagger-ui.html", "/webjars/**").permitAll()
                authorize.requestMatchers("/api/internal/**").permitAll()
                authorize
                    .anyRequest().authenticated()
            }
            .oauth2ResourceServer {
                it.jwt { jwt-> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())}
            }
            .csrf { csrf -> csrf.disable() }
            .cors { }
            .build()
    }

    @Bean
    fun corsConfigurationSource(): CorsConfigurationSource {
        val configuration = CorsConfiguration()
        configuration.allowedOrigins = listOf("http://localhost:5173", "http://localhost:8080")
        configuration.allowedMethods = listOf("GET", "POST", "PUT", "DELETE", "OPTIONS", "HEAD", "PATCH")
        configuration.allowedHeaders = listOf("*")
        configuration.exposedHeaders = listOf(
            "Upload-Offset",
            "Upload-Length",
            "Tus-Resumable",
            "Tus-Version",
            "Tus-Extension",
            "Tus-Max-Size",
            "Location",
            "Upload-Metadata",
            "Upload-Checksum"
        )
        configuration.allowCredentials = true
        
        val source = UrlBasedCorsConfigurationSource()
        source.registerCorsConfiguration("/**", configuration)
        return source
    }
}