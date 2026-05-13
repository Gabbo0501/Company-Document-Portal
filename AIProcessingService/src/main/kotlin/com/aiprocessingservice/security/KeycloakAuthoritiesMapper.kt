package com.aiprocessingservice.security

import org.springframework.core.convert.converter.Converter
import org.springframework.security.core.GrantedAuthority
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.stereotype.Component

@Component
class KeycloakAuthoritiesMapper(
    private val keycloakRealmRoleConverter: KeycloakRealmRoleConverter
) : Converter<Jwt, MutableCollection<GrantedAuthority>> {
    override fun convert(jwt: Jwt): MutableCollection<GrantedAuthority> {
        return keycloakRealmRoleConverter.convert(jwt.claims)
    }
}
