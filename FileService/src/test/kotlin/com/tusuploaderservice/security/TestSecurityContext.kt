package com.tusuploaderservice.security

import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken

object TestSecurityContext {

    fun setUser(userId: String, roles: List<String> = emptyList(), extraClaims: Map<String, Any> = emptyMap()) {
        val claims = mutableMapOf<String, Any>("sub" to userId)

        claims["realm_access"] = mapOf("roles" to roles)
        claims.putAll(extraClaims)

        val jwt = Jwt.withTokenValue("test-token")
            .header("alg", "none")
            .claims { it.putAll(claims) }
            .build()

        val authorities = roles.map { SimpleGrantedAuthority("ROLE_" + it) }
        val authentication = JwtAuthenticationToken(jwt, authorities)

        SecurityContextHolder.getContext().authentication = authentication
    }

    fun clear() {
        SecurityContextHolder.clearContext()
    }
}

