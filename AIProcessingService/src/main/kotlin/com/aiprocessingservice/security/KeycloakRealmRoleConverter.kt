package com.aiprocessingservice.security

import org.springframework.core.convert.converter.Converter
import org.springframework.security.core.GrantedAuthority
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.stereotype.Component

@Component
class KeycloakRealmRoleConverter : Converter<Map<String, Any?>, MutableCollection<GrantedAuthority>> {
    override fun convert(claims: Map<String, Any?>): MutableCollection<GrantedAuthority> {
        val realmRoles = extractRoles(claims["realm_access"], "roles")
        return realmRoles
            .asSequence()
            .map { it.trim().removePrefix("ROLE_").uppercase() }
            .filter { it.isNotBlank() }
            .map { SimpleGrantedAuthority("ROLE_$it") as GrantedAuthority }
            .toCollection(mutableSetOf())
    }

    private fun extractRoles(source: Any?, rolesKey: String): List<String> {
        val map = source as? Map<*, *> ?: return emptyList()
        return (map[rolesKey] as? Collection<*>)?.mapNotNull { it?.toString() } ?: emptyList()
    }
}
