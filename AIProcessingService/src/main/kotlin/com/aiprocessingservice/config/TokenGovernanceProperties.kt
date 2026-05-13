package com.aiprocessingservice.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties(prefix = "ai-governance")
data class TokenGovernanceProperties(
    val totalBudgetTokens: Long = 2_000_000,
    val defaultUserBudgetTokens: Long = 200_000,
    val defaultTeamBudgetTokens: Long = 1_000_000,
    val userBudgets: Map<String, Long> = emptyMap(),
    val teamBudgets: Map<String, Long> = emptyMap(),
    val teamByUser: Map<String, String> = emptyMap(),
    val fallbackTeamName: String = "Unassigned",
)

