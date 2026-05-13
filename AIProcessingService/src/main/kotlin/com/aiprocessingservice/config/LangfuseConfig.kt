package com.aiprocessingservice.config

import com.langfuse.client.LangfuseClient
import org.springframework.beans.factory.annotation.Value
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class LangfuseConfig(
    @Value("\${langfuse.base-url}") private val baseUrl: String,
    @Value("\${langfuse.public-key}") private val publicKey: String,
    @Value("\${langfuse.secret-key}") private val secretKey: String,
) {

    @Bean
    fun langfuseClient(): LangfuseClient {
        return LangfuseClient.builder()
            .url(baseUrl)
            .credentials(publicKey, secretKey)
            .build()
    }
}