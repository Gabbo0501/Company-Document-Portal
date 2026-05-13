package com.apigateway.security

import org.springframework.security.core.GrantedAuthority
import org.springframework.security.core.authority.mapping.GrantedAuthoritiesMapper
import org.springframework.security.oauth2.core.oidc.user.OidcUserAuthority
import org.springframework.security.oauth2.core.user.OAuth2UserAuthority
import org.springframework.stereotype.Component

@Component
class KeycloakAuthoritiesMapper(
    private val keycloakRealmRoleConverter: KeycloakRealmRoleConverter
) : GrantedAuthoritiesMapper {

    override fun mapAuthorities(authorities: Collection<GrantedAuthority>): MutableCollection<out GrantedAuthority> {
        val mappedAuthorities = mutableSetOf<GrantedAuthority>()

        authorities.forEach { authority ->
            mappedAuthorities += authority

            val claimsCandidates = when (authority) {
                is OidcUserAuthority -> listOfNotNull(
                    authority.idToken.claims,
                    authority.userInfo?.claims
                )

                is OAuth2UserAuthority -> listOf(authority.attributes)
                else -> emptyList()
            }

            claimsCandidates.forEach { claims ->
                mappedAuthorities += keycloakRealmRoleConverter.convert(claims)
            }
        }

        return mappedAuthorities
    }
}
