package com.tusuploaderservice.services

import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpHeaders
import org.springframework.http.MediaType
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClientException
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.URI
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper

@Service
class KeycloakTokenService(
    @param:Value("\${keycloak.client-id}")
    private val clientId: String,
    @param:Value("\${keycloak.client-secret}")
    private val clientSecret: String,
    @param:Value("\${keycloak.token-uri}")
    private val tokenUri: String
) {
    private val logger: Logger = LoggerFactory.getLogger(KeycloakTokenService::class.java)
    private val httpClient: HttpClient = HttpClient.newBuilder().build()
    private val mapper = jacksonObjectMapper()

    fun getAccessToken(): String {
        logger.debug("\n\t[DEBUG] [keycloak_token] Requesting service account token\n\ttokenUri={}", tokenUri)

        try {
            val body = StringBuilder()
                .append("grant_type=")
                .append(URLEncoder.encode("client_credentials", StandardCharsets.UTF_8.name()))
                .append("&client_id=")
                .append(URLEncoder.encode(clientId, StandardCharsets.UTF_8.name()))
                .append("&client_secret=")
                .append(URLEncoder.encode(clientSecret, StandardCharsets.UTF_8.name()))
                .toString()

            val request = HttpRequest.newBuilder()
                .uri(URI.create(tokenUri))
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_FORM_URLENCODED_VALUE)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build()

            val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())

            if (response.statusCode() != 200) {
                logger.warn("\n\t[WARNING] [keycloak_token] Token endpoint returned status {} -> {}", response.statusCode(), response.body())
                throw RestClientException("Failed to obtain access token from Keycloak: status ${response.statusCode()}")
            }

            val node = mapper.readTree(response.body())
            val token = node.get("access_token")?.asText()
            if (token.isNullOrBlank()) {
                logger.warn("\n\t[WARNING] [keycloak_token] No access_token in response")
                throw RestClientException("Failed to obtain access token from Keycloak")
            }

            logger.info("\n\t[INFO] [keycloak_token] Token acquired")
            return token
        } catch (ex: Exception) {
            logger.warn("\n\t[WARNING] [keycloak_token] Error while requesting token from Keycloak\n\ttokenUri={}\n\tmessage={}", tokenUri, ex.message)
            throw RestClientException(ex.message ?: "Unknown error")
        }
    }
}
