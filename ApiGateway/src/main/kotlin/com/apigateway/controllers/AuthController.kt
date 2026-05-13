package com.apigateway.controllers

import jakarta.servlet.http.HttpServletRequest
import org.springframework.beans.factory.annotation.Value
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.responses.ApiResponses
import io.swagger.v3.oas.annotations.tags.Tag
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import java.security.Principal

@Tag(name = "Authentication", description = "Endpoints for user authentication and logout")
@RestController
class AuthController(
    @Value("\${app.auth.issuer-uri:\${spring.security.oauth2.client.provider.keycloak.issuer-uri}}")
    private val issuerUri: String
) {

    @Operation(summary = "Get user info", description = "Retrieves information about the currently authenticated user based on OIDC token claims.")
    @GetMapping("/api/auth/userinfo")
    fun getUserInfo(principal: Principal?): Map<String, Any?> {
        if (principal is OAuth2AuthenticationToken) {
            val attributes = principal.principal.attributes
            val authoritiesSpring = principal.authorities

            println("[auth] authorities = $authoritiesSpring")
            println("[auth] realm_access = ${attributes["realm_access"]}")
            println("[auth] resource_access = ${attributes["resource_access"]}")

            val realmRoles = (attributes["realm_access"] as? Map<*, *>)
                ?.get("roles") as? List<*> ?: emptyList<Any?>()

            val resourceAccess = attributes["resource_access"] as? Map<*, *>
            val clientRoles = (resourceAccess?.get("gateway-client") as? Map<*, *>)
                ?.get("roles") as? List<*> ?: emptyList<Any?>()

            val authorities = authoritiesSpring.map { auth ->
                auth.authority.removePrefix("ROLE_").removePrefix("SCOPE_")
            }

            val allRolesRaw = (realmRoles + clientRoles + authorities)
                .mapNotNull { it?.toString() }
                .distinct()

            println("[auth] allRolesRaw = $allRolesRaw")

            val allRoles = allRolesRaw.map { it.lowercase() }

            val role = when {
                allRoles.any { it.contains("admin") } -> "admin"
                allRoles.any { it.contains("manager") } -> "manager"
                allRoles.any { it.contains("staff") } -> "staff"
                else -> {
                    val username = attributes["preferred_username"]?.toString()?.lowercase() ?: ""
                    when {
                        username.contains("admin") -> "admin"
                        username.contains("manager") -> "manager"
                        username.contains("staff") -> "staff"
                        else -> "user"
                    }
                }
            }

            return mapOf(
                "id" to attributes["sub"],
                "sub" to attributes["sub"],
                "email" to attributes["email"],
                "fullName" to attributes["name"],
                "preferred_username" to attributes["preferred_username"],
                "role" to role
            )
        }
        return mapOf("username" to (principal?.name ?: "Anonymous"))
    }

    @Operation(summary = "Logout user", description = "Logs out the user from the current session and redirects to the identity provider logout page.")
    @GetMapping("/api/auth/logout")
    fun logout(request: HttpServletRequest): String {
        request.logout()
        return "redirect:$issuerUri/protocol/openid-connect/logout" +
                "?post_logout_redirect_uri=http://localhost:8080/ui?logout"
    }
}
