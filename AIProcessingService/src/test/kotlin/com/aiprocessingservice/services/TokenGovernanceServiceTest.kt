
package com.aiprocessingservice.services

import com.aiprocessingservice.config.TokenGovernanceProperties
import com.aiprocessingservice.dtos.TokenBudgetUsageDTO
import com.aiprocessingservice.dtos.TokenGovernanceSummaryDTO
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.quality.Strictness
import org.mockito.kotlin.*
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Mono
import com.fasterxml.jackson.databind.JsonNode
import org.springframework.core.ParameterizedTypeReference
import java.time.Instant
import java.util.UUID

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TokenGovernanceServiceTest {

    // ── mocks ────────────────────────────────────────────────────────────────

    private lateinit var authorizedWebClient: WebClient
    private lateinit var webClient: WebClient
    private lateinit var tokenGovernanceProperties: TokenGovernanceProperties

    // WebClient fluent chain – authorized (user-service calls)
    private lateinit var authRequestHeadersUriSpec: WebClient.RequestHeadersUriSpec<*>
    private lateinit var authRequestHeadersSpec: WebClient.RequestHeadersSpec<*>
    private lateinit var authResponseSpec: WebClient.ResponseSpec

    // WebClient fluent chain – plain (Langfuse calls)
    private lateinit var plainRequestHeadersUriSpec: WebClient.RequestHeadersUriSpec<*>
    private lateinit var plainRequestHeadersSpec: WebClient.RequestHeadersSpec<*>
    private lateinit var plainResponseSpec: WebClient.ResponseSpec

    private lateinit var service: TokenGovernanceService

    private val mapper = ObjectMapper()

    companion object {
        private const val PUBLIC_KEY  = "pk-test"
        private const val SECRET_KEY  = "sk-test"
        private const val BASE_URL    = "http://langfuse-test"
        private const val USER_SVC_URL = "http://user-service-test"

        private val FIXED_USER_ID = UUID.randomUUID().toString()
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private fun buildProperties(
        totalBudget: Long = 1_000_000L,
        defaultUser: Long = 100_000L,
        defaultTeam: Long = 500_000L,
        userBudgets: Map<String, Long> = emptyMap(),
        teamBudgets: Map<String, Long> = emptyMap(),
        teamByUser: Map<String, String> = emptyMap(),
        fallbackTeam: String = "general",
    ) = TokenGovernanceProperties(
        totalBudgetTokens = totalBudget,
        defaultUserBudgetTokens = defaultUser,
        defaultTeamBudgetTokens = defaultTeam,
        userBudgets = userBudgets,
        teamBudgets = teamBudgets,
        teamByUser = teamByUser,
        fallbackTeamName = fallbackTeam,
    )

    /** Builds a minimal Langfuse trace JSON node. */
    private fun traceNode(
        id: String = UUID.randomUUID().toString(),
        name: String = "rag-chat-user",
        userName: String = "alice",
        userId: String? = FIXED_USER_ID,
        department: String? = null,
        service: String = "rag",
        timestamp: Instant = Instant.now(),
    ): ObjectNode = mapper.createObjectNode().apply {
        put("id", id)
        put("name", name)
        put("timestamp", timestamp.toString())
        putObject("metadata").apply {
            put("service", service)
            put("userName", userName)
            userId?.let { put("userId", it) }
            department?.let { put("department", it) }
        }
        putObject("input")
    }

    /** Builds a minimal Langfuse observation (GENERATION) JSON node. */
    private fun observationNode(
        traceId: String,
        totalTokens: Long = 0L,
        inputTokens: Long = 0L,
        outputTokens: Long = 0L,
        statusMessage: String = "",
    ): ObjectNode = mapper.createObjectNode().apply {
        put("traceId", traceId)
        put("type", "GENERATION")
        put("statusMessage", statusMessage)
        putObject("usage").apply {
            if (totalTokens > 0) put("total", totalTokens)
            else {
                put("input", inputTokens)
                put("output", outputTokens)
            }
        }
    }

    /** Wraps a list of nodes into the { data: [...], meta: { totalPages: 1 } } envelope. */
    private fun pageEnvelope(nodes: List<JsonNode>): JsonNode =
        mapper.createObjectNode().apply {
            putArray("data").also { arr -> nodes.forEach(arr::add) }
            putObject("meta").apply {
                put("page", 1)
                put("totalPages", 1)
            }
        }

    @Suppress("UNCHECKED_CAST")
    private fun stubPlainWebClientToReturn(vararg pages: JsonNode) {
        plainRequestHeadersUriSpec  = mock<WebClient.RequestHeadersUriSpec<*>>()
        plainRequestHeadersSpec     = mock<WebClient.RequestHeadersSpec<*>>()
        plainResponseSpec           = mock<WebClient.ResponseSpec>()

        whenever(webClient.get()).thenReturn(plainRequestHeadersUriSpec)
        whenever(plainRequestHeadersUriSpec.uri(any<String>())).thenReturn(plainRequestHeadersSpec)
        whenever(plainRequestHeadersSpec.header(any(), any())).thenReturn(plainRequestHeadersSpec)
        whenever(plainRequestHeadersSpec.retrieve()).thenReturn(plainResponseSpec)

        val monos = pages.map { Mono.just(it) } + List(10) { Mono.just(pageEnvelope(emptyList())) }
        var callCount = 0
        whenever(plainResponseSpec.bodyToMono(any<ParameterizedTypeReference<JsonNode>>()))
            .thenAnswer { monos[callCount++.coerceAtMost(monos.lastIndex)] }
    }

    @Suppress("UNCHECKED_CAST")
    private fun stubAuthorizedWebClientToReturnDepartment(department: String?) {
        authRequestHeadersUriSpec = mock<WebClient.RequestHeadersUriSpec<*>>()
        authRequestHeadersSpec    = mock<WebClient.RequestHeadersSpec<*>>()
        authResponseSpec          = mock<WebClient.ResponseSpec>()

        whenever(authorizedWebClient.get()).thenReturn(authRequestHeadersUriSpec)
        whenever(authRequestHeadersUriSpec.uri(any<String>())).thenReturn(authRequestHeadersSpec)
        whenever(authRequestHeadersSpec.retrieve()).thenReturn(authResponseSpec)

        val body = if (department != null)
            mapper.createObjectNode().put("department", department)
        else
            mapper.createObjectNode()

        whenever(authResponseSpec.bodyToMono(any<Class<*>>())).thenReturn(Mono.just(body))
    }

    private fun buildService() = TokenGovernanceService(
        authorizedWebClient        = authorizedWebClient,
        webClient                  = webClient,
        tokenGovernanceProperties  = tokenGovernanceProperties,
        publicKey                  = PUBLIC_KEY,
        secretKey                  = SECRET_KEY,
        baseUrl                    = BASE_URL,
        userServiceBaseUrl         = USER_SVC_URL,
    )

    @BeforeEach
    fun setup() {
        authorizedWebClient     = mock()
        webClient               = mock()
        tokenGovernanceProperties = buildProperties()
    }

    // ── tests ────────────────────────────────────────────────────────────────

    @Test
    fun `should return zero summary when no traces exist`() {
        val tracePage       = pageEnvelope(emptyList())
        val observationPage = pageEnvelope(emptyList())
        stubPlainWebClientToReturn(tracePage, observationPage)

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(0L, result.totalUsedTokens)
        assertEquals(1_000_000L, result.totalBudgetTokens)
        assertEquals(1_000_000L, result.totalRemainingTokens)
        assertTrue(result.users.isEmpty())
        assertTrue(result.teams.isEmpty())
    }

    @Test
    fun `should aggregate token usage for a single user`() {
        val traceId = UUID.randomUUID().toString()
        val trace   = traceNode(id = traceId, userName = "alice")
        val obs     = observationNode(traceId = traceId, totalTokens = 500L)

        stubPlainWebClientToReturn(pageEnvelope(listOf(trace)), pageEnvelope(listOf(obs)))
        stubAuthorizedWebClientToReturnDepartment(null)

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(500L, result.totalUsedTokens)
        assertEquals(1, result.users.size)
        assertEquals("alice", result.users[0].name)
        assertEquals(500L, result.users[0].usedTokens)
    }

    @Test
    fun `should aggregate tokens from multiple observations for same user`() {
        val traceId = UUID.randomUUID().toString()
        val trace   = traceNode(id = traceId, userName = "bob")
        val obs1    = observationNode(traceId = traceId, totalTokens = 200L)
        val obs2    = observationNode(traceId = traceId, totalTokens = 300L)

        stubPlainWebClientToReturn(pageEnvelope(listOf(trace)), pageEnvelope(listOf(obs1, obs2)))
        stubAuthorizedWebClientToReturnDepartment(null)

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(500L, result.totalUsedTokens)
        assertEquals(500L, result.users[0].usedTokens)
    }

    @Test
    fun `should group users under the correct team when department is in trace metadata`() {
        val traceId = UUID.randomUUID().toString()
        val trace   = traceNode(id = traceId, userName = "carol", department = "engineering")
        val obs     = observationNode(traceId = traceId, totalTokens = 100L)

        stubPlainWebClientToReturn(pageEnvelope(listOf(trace)), pageEnvelope(listOf(obs)))

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(1, result.teams.size)
        assertEquals("engineering", result.teams[0].name)
        assertEquals(100L, result.teams[0].usedTokens)
    }

    @Test
    fun `should resolve team from teamByUser mapping when no department available`() {
        val props = buildProperties(teamByUser = mapOf("dave" to "platform"))
        val traceId = UUID.randomUUID().toString()
        // No userId → user-service won't be called; no department → falls through to teamByUser
        val trace = traceNode(id = traceId, userName = "dave", userId = null, department = null)
        val obs   = observationNode(traceId = traceId, totalTokens = 50L)

        stubPlainWebClientToReturn(pageEnvelope(listOf(trace)), pageEnvelope(listOf(obs)))

        service = TokenGovernanceService(
            authorizedWebClient       = authorizedWebClient,
            webClient                 = webClient,
            tokenGovernanceProperties = props,
            publicKey                 = PUBLIC_KEY,
            secretKey                 = SECRET_KEY,
            baseUrl                   = BASE_URL,
            userServiceBaseUrl        = USER_SVC_URL,
        )
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertTrue(result.teams.any { it.name == "platform" })
    }

    @Test
    fun `should use fallback team name when no mapping exists`() {
        val props = buildProperties(fallbackTeam = "misc")
        val traceId = UUID.randomUUID().toString()
        val trace = traceNode(id = traceId, userName = "unknown-user", userId = null, department = null)
        val obs   = observationNode(traceId = traceId, totalTokens = 10L)

        stubPlainWebClientToReturn(pageEnvelope(listOf(trace)), pageEnvelope(listOf(obs)))

        service = TokenGovernanceService(
            authorizedWebClient       = authorizedWebClient,
            webClient                 = webClient,
            tokenGovernanceProperties = props,
            publicKey                 = PUBLIC_KEY,
            secretKey                 = SECRET_KEY,
            baseUrl                   = BASE_URL,
            userServiceBaseUrl        = USER_SVC_URL,
        )
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertTrue(result.teams.any { it.name == "misc" })
    }

    @Test
    fun `should detect throttled observations and count them`() {
        val traceId = UUID.randomUUID().toString()
        val trace   = traceNode(id = traceId, userName = "alice")
        val obs     = observationNode(traceId = traceId, totalTokens = 0L, statusMessage = "rate limit exceeded 429")

        stubPlainWebClientToReturn(pageEnvelope(listOf(trace)), pageEnvelope(listOf(obs)))
        stubAuthorizedWebClientToReturnDepartment(null)

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(1L, result.throttledRequestCount)
        assertEquals(1L, result.users[0].throttledRequestCount)
    }

    @Test
    fun `should detect http 429 observations`() {
        val traceId = UUID.randomUUID().toString()
        val trace   = traceNode(id = traceId, userName = "alice")
        val obs     = observationNode(traceId = traceId, totalTokens = 0L, statusMessage = "HTTP 429 Too Many Requests")

        stubPlainWebClientToReturn(pageEnvelope(listOf(trace)), pageEnvelope(listOf(obs)))
        stubAuthorizedWebClientToReturnDepartment(null)

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(1L, result.http429Count)
    }

    @Test
    fun `should skip observations with blank traceId`() {
        val trace = traceNode(userName = "alice")
        val obs   = mapper.createObjectNode().apply {
            put("traceId", "")          // blank → must be skipped
            putObject("usage").put("total", 999L)
        }

        stubPlainWebClientToReturn(pageEnvelope(listOf(trace)), pageEnvelope(listOf(obs)))
        stubAuthorizedWebClientToReturnDepartment(null)

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(0L, result.totalUsedTokens)
    }

    @Test
    fun `should skip observations whose traceId does not match any trace`() {
        val trace = traceNode(id = "trace-A", userName = "alice")
        val obs   = observationNode(traceId = "trace-UNKNOWN", totalTokens = 999L)

        stubPlainWebClientToReturn(pageEnvelope(listOf(trace)), pageEnvelope(listOf(obs)))
        stubAuthorizedWebClientToReturnDepartment(null)

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(0L, result.totalUsedTokens)
    }

    @Test
    fun `should skip traces older than the since timestamp`() {
        val oldTrace = traceNode(
            userName  = "alice",
            timestamp = Instant.now().minusSeconds(7200),   // 2 h ago
        )
        val obs = observationNode(traceId = oldTrace.path("id").asText(), totalTokens = 500L)

        val since = Instant.now().minusSeconds(3600)        // only last 1 h
        stubPlainWebClientToReturn(pageEnvelope(listOf(oldTrace)), pageEnvelope(listOf(obs)))

        service = buildService()
        val result = service.getSummary(since)

        assertEquals(0L, result.totalUsedTokens)
        assertTrue(result.users.isEmpty())
    }

    @Test
    fun `should skip traces that are not AI-related`() {
        val nonAiTrace = traceNode(name = "payment-service", service = "billing")
        val obs = observationNode(traceId = nonAiTrace.path("id").asText(), totalTokens = 300L)

        stubPlainWebClientToReturn(pageEnvelope(listOf(nonAiTrace)), pageEnvelope(listOf(obs)))

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(0L, result.totalUsedTokens)
    }

    @Test
    fun `should respect custom user budget from properties`() {
        val props = buildProperties(userBudgets = mapOf("alice" to 200_000L))
        val traceId = UUID.randomUUID().toString()
        val trace   = traceNode(id = traceId, userName = "alice", userId = null)
        val obs     = observationNode(traceId = traceId, totalTokens = 50_000L)

        stubPlainWebClientToReturn(pageEnvelope(listOf(trace)), pageEnvelope(listOf(obs)))

        service = TokenGovernanceService(
            authorizedWebClient       = authorizedWebClient,
            webClient                 = webClient,
            tokenGovernanceProperties = props,
            publicKey                 = PUBLIC_KEY,
            secretKey                 = SECRET_KEY,
            baseUrl                   = BASE_URL,
            userServiceBaseUrl        = USER_SVC_URL,
        )
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(200_000L, result.users[0].budgetTokens)
        assertEquals(150_000L, result.users[0].remainingTokens)
    }

    @Test
    fun `should extract tokens from input+output when total field is absent`() {
        val traceId = UUID.randomUUID().toString()
        val trace   = traceNode(id = traceId, userName = "alice")
        val obs     = observationNode(traceId = traceId, inputTokens = 120L, outputTokens = 80L)

        stubPlainWebClientToReturn(pageEnvelope(listOf(trace)), pageEnvelope(listOf(obs)))
        stubAuthorizedWebClientToReturnDepartment(null)

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(200L, result.totalUsedTokens)
    }

    @Test
    fun `should cap remainingTokens at zero when usage exceeds budget`() {
        val props = buildProperties(totalBudget = 100L)
        val traceId = UUID.randomUUID().toString()
        val trace   = traceNode(id = traceId, userName = "alice", userId = null)
        val obs     = observationNode(traceId = traceId, totalTokens = 999L)

        stubPlainWebClientToReturn(pageEnvelope(listOf(trace)), pageEnvelope(listOf(obs)))

        service = TokenGovernanceService(
            authorizedWebClient       = authorizedWebClient,
            webClient                 = webClient,
            tokenGovernanceProperties = props,
            publicKey                 = PUBLIC_KEY,
            secretKey                 = SECRET_KEY,
            baseUrl                   = BASE_URL,
            userServiceBaseUrl        = USER_SVC_URL,
        )
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(0L, result.totalRemainingTokens)
    }

    @Test
    fun `should return at most 10 users sorted by descending token usage`() {
        val traces = (1..15).map { i ->
            traceNode(
                id       = "trace-$i",
                userName = "user-$i",
                userId   = null,
            )
        }
        val observations = (1..15).map { i ->
            observationNode(traceId = "trace-$i", totalTokens = i * 100L)
        }

        stubPlainWebClientToReturn(pageEnvelope(traces), pageEnvelope(observations))

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(10, result.users.size)
        // Top user should have the highest token count (user-15 → 1500 tokens)
        assertEquals(1500L, result.users[0].usedTokens)
        // List must be in descending order
        val sorted = result.users.map { it.usedTokens }.zipWithNext().all { (a, b) -> a >= b }
        assertTrue(sorted)
    }

    @Test
    fun `should cache department lookup and call user service only once per userId`() {
        val userId  = UUID.randomUUID().toString()
        val traceId1 = UUID.randomUUID().toString()
        val traceId2 = UUID.randomUUID().toString()

        val trace1 = traceNode(id = traceId1, userName = "alice", userId = userId, department = null)
        val trace2 = traceNode(id = traceId2, userName = "alice", userId = userId, department = null)
        val obs1   = observationNode(traceId = traceId1, totalTokens = 100L)
        val obs2   = observationNode(traceId = traceId2, totalTokens = 200L)

        stubPlainWebClientToReturn(pageEnvelope(listOf(trace1, trace2)), pageEnvelope(listOf(obs1, obs2)))
        stubAuthorizedWebClientToReturnDepartment("engineering")

        service = buildService()
        service.getSummary(Instant.now().minusSeconds(3600))

        // User service should have been hit exactly once despite two traces with the same userId
        verify(authorizedWebClient, times(1)).get()
    }

    @Test
    fun `should not call user service when userId is blank or null`() {
        val traceId = UUID.randomUUID().toString()
        val trace   = traceNode(id = traceId, userName = "anonymous", userId = null, department = null)
        val obs     = observationNode(traceId = traceId, totalTokens = 10L)

        stubPlainWebClientToReturn(pageEnvelope(listOf(trace)), pageEnvelope(listOf(obs)))

        service = buildService()
        service.getSummary(Instant.now().minusSeconds(3600))

        verify(authorizedWebClient, never()).get()
    }

    @Test
    fun `should return correct usagePercentage`() {
        val props = buildProperties(totalBudget = 1000L)
        val traceId = UUID.randomUUID().toString()
        val trace   = traceNode(id = traceId, userName = "alice", userId = null)
        val obs     = observationNode(traceId = traceId, totalTokens = 250L)

        stubPlainWebClientToReturn(pageEnvelope(listOf(trace)), pageEnvelope(listOf(obs)))

        service = TokenGovernanceService(
            authorizedWebClient       = authorizedWebClient,
            webClient                 = webClient,
            tokenGovernanceProperties = props,
            publicKey                 = PUBLIC_KEY,
            secretKey                 = SECRET_KEY,
            baseUrl                   = BASE_URL,
            userServiceBaseUrl        = USER_SVC_URL,
        )
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(25.0, result.totalUsagePercentage)
    }

    @Test
    fun `should handle WebClient returning null gracefully`() {
        plainRequestHeadersUriSpec  = mock<WebClient.RequestHeadersUriSpec<*>>()
        plainRequestHeadersSpec     = mock<WebClient.RequestHeadersSpec<*>>()
        plainResponseSpec           = mock<WebClient.ResponseSpec>()

        whenever(webClient.get()).thenReturn(plainRequestHeadersUriSpec)
        whenever(plainRequestHeadersUriSpec.uri(any<String>())).thenReturn(plainRequestHeadersSpec)
        whenever(plainRequestHeadersSpec.header(any(), any())).thenReturn(plainRequestHeadersSpec)
        whenever(plainRequestHeadersSpec.retrieve()).thenReturn(plainResponseSpec)
        whenever(plainResponseSpec.bodyToMono(any<ParameterizedTypeReference<JsonNode>>()))
            .thenReturn(Mono.empty())

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(0L, result.totalUsedTokens)
        assertTrue(result.users.isEmpty())
    }

    @Test
    fun `should follow pagination when meta uses currentPage and lastPage`() {
        val trace1 = traceNode(id = "trace-page-1", userName = "alice", userId = null)
        val trace2 = traceNode(id = "trace-page-2", userName = "bob", userId = null)
        val tracePage1 = mapper.createObjectNode().apply {
            putArray("data").add(trace1)
            putObject("meta").apply {
                put("currentPage", 1)
                put("lastPage", 2)
            }
        }
        val tracePage2 = mapper.createObjectNode().apply {
            putArray("data").add(trace2)
            putObject("meta").apply {
                put("currentPage", 2)
                put("lastPage", 2)
            }
        }
        val observations = pageEnvelope(
            listOf(
                observationNode("trace-page-1", totalTokens = 10L),
                observationNode("trace-page-2", totalTokens = 20L),
            )
        )

        stubPlainWebClientToReturn(tracePage1, tracePage2, observations)

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(30L, result.totalUsedTokens)
        assertEquals(2, result.users.size)
    }

    @Test
    fun `should continue pagination when batch size reaches page size without total pages`() {
        val firstPageTraces = (1..100).map { i ->
            traceNode(id = "trace-$i", userName = "user-$i", userId = null)
        }
        val secondPageTrace = traceNode(id = "trace-101", userName = "user-101", userId = null)
        val tracePage1 = mapper.createObjectNode().apply {
            putArray("data").also { arr -> firstPageTraces.forEach(arr::add) }
            putObject("meta").put("page", 1)
        }
        val tracePage2 = mapper.createObjectNode().apply {
            putArray("data").add(secondPageTrace)
            putObject("meta").put("page", 2)
        }
        val observations = pageEnvelope(listOf(observationNode("trace-101", totalTokens = 101L)))

        stubPlainWebClientToReturn(tracePage1, tracePage2, observations)

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(101L, result.totalUsedTokens)
        assertTrue(result.users.any { it.name == "user-101" })
    }

    @Test
    fun `should extract token counts from usageDetails tokenUsage and top level fields`() {
        val traces = listOf(
            traceNode(id = "trace-usage-details", userName = "details", userId = null),
            traceNode(id = "trace-token-usage", userName = "tokenUsage", userId = null),
            traceNode(id = "trace-prompt-completion", userName = "promptCompletion", userId = null),
            traceNode(id = "trace-total", userName = "total", userId = null),
        )
        val obsUsageDetails = mapper.createObjectNode().apply {
            put("traceId", "trace-usage-details")
            putObject("usageDetails").apply {
                put("input", 11L)
                put("output", 12L)
            }
        }
        val obsTokenUsage = mapper.createObjectNode().apply {
            put("traceId", "trace-token-usage")
            putObject("tokenUsage").put("total", 30L)
        }
        val obsPromptCompletion = mapper.createObjectNode().apply {
            put("traceId", "trace-prompt-completion")
            put("promptTokens", 7L)
            put("completionTokens", 8L)
        }
        val obsTotal = mapper.createObjectNode().apply {
            put("traceId", "trace-total")
            put("totalTokens", 9L)
        }

        stubPlainWebClientToReturn(
            pageEnvelope(traces),
            pageEnvelope(listOf(obsUsageDetails, obsTokenUsage, obsPromptCompletion, obsTotal))
        )

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(77L, result.totalUsedTokens)
    }

    @Test
    fun `should detect http 429 from statusCode metadata and output fields`() {
        val traces = listOf(
            traceNode(id = "trace-status", userName = "status", userId = null),
            traceNode(id = "trace-metadata", userName = "metadata", userId = null),
            traceNode(id = "trace-output", userName = "output", userId = null),
        )
        val directStatus = mapper.createObjectNode().apply {
            put("traceId", "trace-status")
            put("statusCode", 429)
        }
        val metadataStatus = mapper.createObjectNode().apply {
            put("traceId", "trace-metadata")
            putObject("metadata").put("statusCode", 429)
        }
        val outputStatus = mapper.createObjectNode().apply {
            put("traceId", "trace-output")
            putObject("output").put("statusCode", 429)
        }

        stubPlainWebClientToReturn(pageEnvelope(traces), pageEnvelope(listOf(directStatus, metadataStatus, outputStatus)))

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(3L, result.http429Count)
    }

    @Test
    fun `should detect throttling from status output error and metadata error`() {
        val traces = listOf(
            traceNode(id = "trace-status", userName = "status", userId = null),
            traceNode(id = "trace-output", userName = "output", userId = null),
            traceNode(id = "trace-metadata", userName = "metadata", userId = null),
        )
        val statusThrottle = mapper.createObjectNode().apply {
            put("traceId", "trace-status")
            put("status", "THROTTLED")
        }
        val outputThrottle = mapper.createObjectNode().apply {
            put("traceId", "trace-output")
            putObject("output").put("error", "rate limit exceeded")
        }
        val metadataThrottle = mapper.createObjectNode().apply {
            put("traceId", "trace-metadata")
            putObject("metadata").put("error", "throttle guard")
        }

        stubPlainWebClientToReturn(pageEnvelope(traces), pageEnvelope(listOf(statusThrottle, outputThrottle, metadataThrottle)))

        service = buildService()
        val result = service.getSummary(Instant.now().minusSeconds(3600))

        assertEquals(3L, result.throttledRequestCount)
    }
}
