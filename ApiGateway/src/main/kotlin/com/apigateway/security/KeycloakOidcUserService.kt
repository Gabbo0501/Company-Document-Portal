package com.apigateway.security

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import org.springframework.security.core.GrantedAuthority
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser
import org.springframework.security.oauth2.core.oidc.user.OidcUser
import org.springframework.stereotype.Component
import java.nio.charset.StandardCharsets
import java.util.Base64

@Component
class KeycloakOidcUserService(
    private val keycloakAuthoritiesMapper: KeycloakAuthoritiesMapper,
    private val keycloakRealmRoleConverter: KeycloakRealmRoleConverter
) : OAuth2UserService<OidcUserRequest, OidcUser> {

    private val delegate = OidcUserService()
    private val objectMapper = ObjectMapper()

    override fun loadUser(userRequest: OidcUserRequest): OidcUser {
        val oidcUser = delegate.loadUser(userRequest)

        val mappedAuthorities = keycloakAuthoritiesMapper
            .mapAuthorities(oidcUser.authorities)
            .toMutableSet<GrantedAuthority>()

        val accessTokenClaims = decodeAccessTokenClaims(userRequest.accessToken.tokenValue)
        mappedAuthorities += keycloakRealmRoleConverter.convert(accessTokenClaims)

        val nameAttributeKey = if (oidcUser.userInfo?.claims?.containsKey("preferred_username") == true) {
            "preferred_username"
        } else {
            "sub"
        }

        return DefaultOidcUser(mappedAuthorities, oidcUser.idToken, oidcUser.userInfo, nameAttributeKey)
    }

    private fun decodeAccessTokenClaims(tokenValue: String): Map<String, Any?> {
        val parts = tokenValue.split(".")
        if (parts.size < 2) return emptyMap()

        return try {
            val payloadJson = String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
            objectMapper.readValue(payloadJson, object : TypeReference<Map<String, Any?>>() {})
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
