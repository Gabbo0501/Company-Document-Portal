package com.userdetailservice.config

import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.info.Info
import io.swagger.v3.oas.models.servers.Server
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class OpenAPIConfig {

    @Bean
    fun getOpenApiDocumentation(): OpenAPI = OpenAPI()
        .info(
            Info()
                .title("User Detail Service API")
                .version("1.0.0")
                .description("API documentation for User Detail Service")
        )
        .addServersItem(Server().url("http://localhost:8081").description("UserDetailService local"))
}