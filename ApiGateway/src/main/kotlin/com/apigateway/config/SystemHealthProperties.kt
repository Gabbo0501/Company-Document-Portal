package com.apigateway.config

import org.springframework.boot.context.properties.ConfigurationProperties
import java.time.Duration

@ConfigurationProperties(prefix = "system.health")
data class SystemHealthProperties(
    val refreshInterval: Duration = Duration.ofSeconds(10),
    val staleAfter: Duration = Duration.ofSeconds(30),
    val components: List<SystemHealthComponentProperties> = emptyList()
)

data class SystemHealthComponentProperties(
    val name: String,
    val type: ComponentType = ComponentType.SERVICE,
    val critical: Boolean = true,
    val check: SystemHealthCheckProperties
)

enum class ComponentType {
    SERVICE,
    DEPENDENCY
}

data class SystemHealthCheckProperties(
    val mode: CheckMode = CheckMode.HTTP,
    val url: String? = null,
    val host: String? = null,
    val port: Int? = null,
    val timeout: Duration = Duration.ofSeconds(2)
)

enum class CheckMode {
    HTTP,
    TCP
}
