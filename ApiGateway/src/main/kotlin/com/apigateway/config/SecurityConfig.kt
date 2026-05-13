package com.apigateway.config

import com.apigateway.security.KeycloakAuthoritiesMapper
import com.apigateway.security.KeycloakOidcUserService
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.HttpStatus
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.authentication.HttpStatusEntryPoint
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter
import org.springframework.security.web.csrf.CookieCsrfTokenRepository
import org.springframework.security.web.csrf.CsrfToken
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler
import org.springframework.security.web.access.AccessDeniedHandler
import org.springframework.security.web.csrf.InvalidCsrfTokenException
import org.springframework.security.web.csrf.MissingCsrfTokenException
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource
import org.springframework.web.filter.OncePerRequestFilter

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
class SecurityConfig(
    private val crr: ClientRegistrationRepository,
    private val keycloakAuthoritiesMapper: KeycloakAuthoritiesMapper,
    private val keycloakOidcUserService: KeycloakOidcUserService
) {
    fun oidcLogoutSuccessHandler() = OidcClientInitiatedLogoutSuccessHandler(crr)
        .also { it.setPostLogoutRedirectUri("{baseUrl}/ui?logout") }

    @Bean
    fun filterChain(http: HttpSecurity): SecurityFilterChain {
        // Use CsrfTokenRequestAttributeHandler to ensure the token is available as a request attribute
        val csrfTokenRequestHandler = CsrfTokenRequestAttributeHandler()
        csrfTokenRequestHandler.setCsrfRequestAttributeName("_csrf")

       return http
            .authorizeHttpRequests {
                it
                    .requestMatchers("/api/gateway/actuator/**").permitAll()
                    .requestMatchers("/ui", "/ui/", "/ui/**").permitAll()
                    .requestMatchers("/favicon.ico", "/index.html", "/assets/**", "/static/**").permitAll()
                    .requestMatchers("/login").permitAll()
                    .requestMatchers("/api/admin/**").hasRole("ADMIN")
                    .requestMatchers("/api/**").authenticated()
                    .requestMatchers("/logout").permitAll()
                    .anyRequest().authenticated()
            }
            .oauth2Login { oauth2 ->
                oauth2.userInfoEndpoint { userInfo ->
                    userInfo.userAuthoritiesMapper(keycloakAuthoritiesMapper)
                    userInfo.oidcUserService(keycloakOidcUserService)
                }
                oauth2.defaultSuccessUrl("/ui/", true)
            }
            .logout { it.logoutSuccessHandler(oidcLogoutSuccessHandler()) }
            .csrf { csrf ->
                // Explicitly configure cookie/header names to match frontend usage
                val repo = CookieCsrfTokenRepository.withHttpOnlyFalse()
                repo.setCookieName("XSRF-TOKEN")
                repo.setHeaderName("X-XSRF-TOKEN")
                repo.cookiePath = "/"
                csrf
                    .csrfTokenRepository(repo)
                    .csrfTokenRequestHandler(csrfTokenRequestHandler)
                    .ignoringRequestMatchers("/logout")
            }
           .cors { }
           // Add filter to force CSRF token to be written to cookie on every request
           .addFilterAfter(CsrfCookieFilter(), BasicAuthenticationFilter::class.java)
           .exceptionHandling { eh ->
               // Return 401 for API calls instead of redirecting to log in (avoids CORS issues)
               eh.defaultAuthenticationEntryPointFor(
                   HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                   PathPatternRequestMatcher.withDefaults().matcher("/api/**")
               )
               eh.accessDeniedHandler(CsrfAccessDeniedHandler())
           }
            .build()
    }

    @Bean
    fun corsConfigurationSource(): CorsConfigurationSource {
        val configuration = CorsConfiguration()
        // Allow both dev server (5173) and gateway (8080) to communicate with APIs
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
        configuration.allowCredentials = true // necessary to forward cookies for CSRF/session

        val source = UrlBasedCorsConfigurationSource()
        source.registerCorsConfiguration("/**", configuration)
        return source
    }
}

/**
 * Filter that forces the CSRF token to be written to the cookie.
 * In Spring Security 6, the CSRF token is lazily loaded and won't be written
 * to the cookie unless explicitly accessed. This filter ensures the token
 * is always available for SPA clients that need to read it from the cookie.
 */
class CsrfCookieFilter : OncePerRequestFilter() {
    override fun doFilterInternal(
        request: HttpServletRequest,
        response: HttpServletResponse,
        filterChain: FilterChain
    ) {
        val csrfToken = request.getAttribute("_csrf") as? CsrfToken
        // Force the token to be loaded, which will trigger the cookie to be written
        csrfToken?.token
        filterChain.doFilter(request, response)
    }
}

class CsrfAccessDeniedHandler : AccessDeniedHandler {
    override fun handle(request: HttpServletRequest, response: HttpServletResponse, accessDeniedException: org.springframework.security.access.AccessDeniedException) {
        val header = request.getHeader("X-XSRF-TOKEN")
        val csrfToken = request.getAttribute("_csrf") as? CsrfToken
        val expected = csrfToken?.token
        when (accessDeniedException) {
            is MissingCsrfTokenException -> {
                println("[CSRF] Missing token. Header=\"$header\" Expected=\"$expected\" Path=${request.requestURI}")
            }
            is InvalidCsrfTokenException -> {
                println("[CSRF] Invalid token. Header=\"$header\" Expected=\"$expected\" Path=${request.requestURI}")
            }
            else -> {
                val authorities = request.userPrincipal?.name ?: "anonymous"
                println("[AUTHZ] Access denied: ${accessDeniedException.javaClass.simpleName} Path=${request.requestURI} Principal=$authorities")
            }
        }
        response.sendError(HttpServletResponse.SC_FORBIDDEN)
    }
}