package com.tusuploaderservice.config

import io.minio.MinioClient
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class MinIOConfig(private val properties: MinIOProperties) {

    @Bean
    fun minioClient(): MinioClient {
        val builder = MinioClient.builder()
            .endpoint(properties.url)
            .credentials(properties.accessKey, properties.secretKey)

        return builder.build()
    }
}