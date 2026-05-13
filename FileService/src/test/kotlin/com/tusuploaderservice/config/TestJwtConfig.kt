package com.tusuploaderservice.config

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtDecoder
import java.time.Instant
import java.util.*

@TestConfiguration
class TestJwtConfig {
    companion object {
        // Fixed user ID for all tests - ensures consistency across requests
        const val TEST_USER_ID = "00000000-0000-0000-0000-000000000001"
    }

    @Bean
    @Primary
    fun jwtDecoder(): JwtDecoder = object : JwtDecoder {
        override fun decode(token: String): Jwt {
            val now = Instant.now()
            val headers = mapOf("alg" to "none")
            val claims = mutableMapOf<String, Any>(
                "sub" to TEST_USER_ID,
                "preferred_username" to "test-user",
                "scope" to "openid profile email",
                "realm_access" to mapOf("roles" to listOf("admin", "manager", "staff")),
                "iat" to now.epochSecond,
                "exp" to now.plusSeconds(3600).epochSecond,
                "iss" to "http://localhost/test-issuer"
            )
            return Jwt.withTokenValue(token)
                .headers { it.putAll(headers) }
                .claims { it.putAll(claims) }
                .issuedAt(now)
                .expiresAt(now.plusSeconds(3600))
                .build()
        }
    }
}
