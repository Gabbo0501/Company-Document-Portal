package com.apigateway.security

import org.springframework.core.convert.converter.Converter
import org.springframework.security.core.GrantedAuthority
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.stereotype.Component

@Component
class KeycloakRealmRoleConverter : Converter<Map<String, Any?>, MutableCollection<GrantedAuthority>> {

    override fun convert(claims: Map<String, Any?>): MutableCollection<GrantedAuthority> {
        val realmRoles = extractRoles(claims["realm_access"], "roles")
        val resourceRoles = extractResourceRoles(claims["resource_access"], "gateway-client")

        return (realmRoles + resourceRoles)
            .asSequence()
            .map { it.trim().removePrefix("ROLE_") }
            .map {
                it.uppercase()
                    .replace(Regex("[^A-Z0-9]+"), "_")
                    .trim('_')
            }
            .filter { it.isNotBlank() }
            .map { SimpleGrantedAuthority("ROLE_$it") as GrantedAuthority }
            .toCollection(mutableSetOf())
    }

    private fun extractRoles(source: Any?, rolesKey: String): List<String> {
        val map = source as? Map<*, *> ?: return emptyList()
        return (map[rolesKey] as? Collection<*>)?.mapNotNull { it?.toString() } ?: emptyList()
    }

    private fun extractResourceRoles(source: Any?, clientId: String): List<String> {
        val resourceAccess = source as? Map<*, *> ?: return emptyList()
        val clientAccess = resourceAccess[clientId] as? Map<*, *> ?: return emptyList()
        return (clientAccess["roles"] as? Collection<*>)?.mapNotNull { it?.toString() } ?: emptyList()
    }
}
