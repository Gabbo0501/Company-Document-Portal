package com.userdetailservice.config

import org.keycloak.admin.client.Keycloak
import org.keycloak.admin.client.KeycloakBuilder
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class KeycloakConfig {

    @Value("\${keycloak.admin.server-url}")
    private lateinit var serverUrl: String

    @Value("\${keycloak.admin.username}")
    private lateinit var username: String

    @Value("\${keycloak.admin.password}")
    private lateinit var password: String

    @Bean
    fun keycloak(): Keycloak {
        // Authenticate against master realm with admin-cli client
        // This gives full admin access to manage users in any realm
        return KeycloakBuilder.builder()
            .serverUrl(serverUrl)
            .realm("master")
            .clientId("admin-cli")
            .username(username)
            .password(password)
            .build()
    }
}
