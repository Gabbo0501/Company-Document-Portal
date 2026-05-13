package com.aiprocessingservice.config

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtDecoder
import java.time.Instant

@TestConfiguration
class TestJwtConfig {
    companion object {
        const val TEST_USER_ID = "00000000-0000-0000-0000-000000000001"
        const val AI_WORKER_USER_ID = "00000000-0000-0000-0000-000000000002"
    }

    @Bean
    @Primary
    fun jwtDecoder(): JwtDecoder = JwtDecoder { token ->
        val now = Instant.now()
        val headers = mapOf("alg" to "none")

        val roles = when {
            token.contains("ai-worker") -> listOf("ai-worker")
            token.contains("admin") -> listOf("admin", "manager", "staff")
            token.contains("invalid") -> listOf()
            else -> listOf("staff")
        }

        val userId = when {
            token.contains("ai-worker") -> AI_WORKER_USER_ID
            else -> TEST_USER_ID
        }

        val claims = mutableMapOf(
            "sub" to userId,
            "preferred_username" to "test-user",
            "scope" to "openid profile email",
            "realm_access" to mapOf("roles" to roles),
            "iat" to now.epochSecond,
            "exp" to now.plusSeconds(3600).epochSecond,
            "iss" to "http://localhost/test-issuer"
        )

        Jwt.withTokenValue(token)
            .headers { it.putAll(headers) }
            .claims { it.putAll(claims) }
            .issuedAt(now)
            .expiresAt(now.plusSeconds(3600))
            .build()
    }
}