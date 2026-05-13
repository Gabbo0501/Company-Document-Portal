package com.tusuploaderservice.services

import com.tusuploaderservice.dtos.UserDTO
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpHeaders
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.util.UUID

@Service
class UserDetailServiceClient(
    @param:Value("\${userdetail.service.url}")
    private val userDetailServiceUrl: String,
    restClientBuilder: RestClient.Builder,
    private val keycloakTokenService: KeycloakTokenService
) {
    private val logger: Logger = LoggerFactory.getLogger(UserDetailServiceClient::class.java)

    private val restClient: RestClient = restClientBuilder
        .baseUrl(userDetailServiceUrl)
        .build()

    fun getUserById(userId: UUID): UserDTO? {
        logger.debug("\n\t[DEBUG] [user_client][get_user] Fetching user from user-service\n\tuserId={}\n\tserviceUrl={}", userId, userDetailServiceUrl)

        return try {
            val token = keycloakTokenService.getAccessToken()
            val res = restClient.get()
                .uri("/api/users/{id}", userId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer $token")
                .retrieve()
                .body(UserDTO::class.java)

            logger.info("\n\t[INFO] [user_client][get_user] User retrieved\n\tuserId={}", userId)
            res
        } catch (ex: RestClientException) {
            logger.warn("\n\t[WARNING] [user_client][get_user] Failed to fetch user from user-service\n\tuserId={}\n\tserviceUrl={}\n\tmessage={}", userId, userDetailServiceUrl, ex.message)
            null
        }
    }

    fun userExists(userId: UUID): Boolean {
        logger.debug("\n\t[DEBUG] [user_client][exists] Checking user existence\n\tuserId={}", userId)

        val exists = getUserById(userId) != null

        logger.info("\n\t[INFO] [user_client][exists] User existence result\n\tuserId={}\n\texists={}", userId, exists)
        return exists
    }
}
