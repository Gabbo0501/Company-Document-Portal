package com.aiprocessingservice.services

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.web.reactive.function.client.WebClient
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class AiInsightsServiceUnitTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var service: AiInsightsService

    @BeforeEach
    fun setup() {
        mockWebServer = MockWebServer()
        mockWebServer.start()

        service = AiInsightsService(
            webClient = WebClient.builder().build(),
            publicKey = "pk-test",
            secretKey = "sk-test",
            baseUrl = mockWebServer.url("/").toString().removeSuffix("/"),
            aiTokensCost = 0.002,
        )
    }

    @AfterEach
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun `getGlobalInsights should aggregate traces score and token usage`() {
        enqueueJson(
            """
            {
              "data": [
                {
                  "id": "trace-1",
                  "timestamp": "2026-03-27T09:10:00Z",
                  "metadata": {
                    "filename": "doc-1.pdf",
                    "status": "COMPLETED",
                    "model": "llama-3.3"
                  },
                  "scores": [
                    {"name": "ai_metadata_user_validation", "value": 1.0}
                  ]
                },
                {
                  "id": "trace-2",
                  "timestamp": "2026-03-27T09:09:00Z",
                  "metadata": {
                    "filename": "doc-2.pdf",
                    "status": "COMPLETED",
                    "model": "gpt-4o-mini"
                  },
                  "scores": [
                    {"name": "ai_metadata_user_validation", "value": 0.0}
                  ]
                }
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )

        enqueueJson(
            """
            {
              "data": [
                {"traceId": "trace-1", "usage": {"input": 100, "output": 20}},
                {"traceId": "trace-2", "usage": {"total": 50}},
                {"traceId": "other-trace", "usage": {"total": 999}}
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )

        val result = service.getGlobalInsights()

        assertEquals(2, result.totalProcessedFiles)
        assertEquals(0.5, result.averageUserRating)
        assertEquals(170L, result.totalTokensUsed)
        assertEquals(0.00034, result.estimatedCostUsd)
        assertEquals(1, result.fileProcessingModelDistribution["llama-3.3"])
        assertEquals(1, result.fileProcessingModelDistribution["gpt-4o-mini"])
        assertEquals("trace-1", result.fileProcessingRecentActivity.first().traceId)

        val tracesRequest = mockWebServer.takeRequest()
        assertTrue(tracesRequest.path!!.contains("/api/public/traces"))
        assertTrue(tracesRequest.path!!.contains("limit=100"))
        assertTrue(tracesRequest.path!!.contains("page=1"))
        assertNotNull(tracesRequest.getHeader("Authorization"))

        val observationsRequest = mockWebServer.takeRequest()
        assertTrue(observationsRequest.path!!.contains("/api/public/observations"))
        assertTrue(observationsRequest.path!!.contains("type=GENERATION"))
    }

    @Test
    fun `getGlobalInsights should exclude validation-only traces from file processing activity`() {
        enqueueJson(
            """
            {
              "data": [
                {
                  "id": "trace-process",
                  "name": "ai-file-processing-file-1",
                  "timestamp": "2026-03-27T09:10:00Z",
                  "metadata": {
                    "service": "file-processing",
                    "filename": "doc-1.pdf",
                    "status": "COMPLETED",
                    "model": "llama-3.3",
                    "trigger": "UPLOAD"
                  },
                  "scores": [
                    {"name": "ai_metadata_user_validation", "value": 1.0}
                  ]
                },
                {
                  "id": "trace-validate",
                  "name": "ai-file-processing-file-1-validation",
                  "timestamp": "2026-03-27T09:11:00Z",
                  "input": {
                    "trigger": "VALIDATE"
                  },
                  "metadata": {
                    "service": "file-processing",
                    "filename": "doc-1.pdf",
                    "status": "REJECTED",
                    "model": "llama-3.3"
                  },
                  "output": {"status": "REFUSED"},
                  "scores": [
                    {"name": "ai_metadata_user_validation", "value": 0.0}
                  ]
                },
                {
                  "id": "trace-legacy-refuse",
                  "name": "ai-file-processing-file-1-refuse",
                  "timestamp": "2026-03-27T09:12:00Z",
                  "metadata": {
                    "service": "file-processing",
                    "filename": "doc-1.pdf",
                    "status": "REJECTED",
                    "model": "llama-3.3"
                  },
                  "output": {"status": "REFUSED"}
                }
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )

        enqueueJson(
            """
            {
              "data": [
                {"traceId": "trace-process", "usage": {"total": 50}}
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )

        val result = service.getGlobalInsights()

        assertEquals(1, result.totalProcessedFiles)
        assertEquals(0.5, result.averageUserRating)
        assertEquals(1, result.fileProcessingRecentActivity.size)
        assertEquals("trace-process", result.fileProcessingRecentActivity.first().traceId)
        assertEquals(1, result.fileProcessingModelDistribution["llama-3.3"])
    }

    @Test
    fun `getGlobalInsights should return safe defaults when traces endpoint fails`() {
        enqueueJson("{\"error\":\"boom\"}", 500)

        val result = service.getGlobalInsights()

        assertEquals(0, result.totalProcessedFiles)
        assertEquals(0.0, result.averageUserRating)
        assertEquals(0L, result.totalTokensUsed)
        assertEquals(0.0, result.estimatedCostUsd)
        assertEquals(emptyMap(), result.fileProcessingModelDistribution)
        assertEquals(emptyMap(), result.ragChatModelDistribution)
        assertEquals(emptyList(), result.fileProcessingRecentActivity)
        assertEquals(emptyList(), result.ragChatRecentActivity)
    }

    @Test
    fun `getGlobalInsights should keep traces and fallback token usage to zero when observations fail`() {
        enqueueJson(
            """
            {
              "data": [
                {
                  "id": "trace-1",
                  "timestamp": "2026-03-27T09:10:00Z",
                  "metadata": {"filename": "doc-1.pdf", "model": "llama-3.3"},
                  "scores": [{"name": "ai_metadata_user_validation", "value": 1.0}]
                }
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )
        enqueueJson("{\"error\":\"down\"}", 500)

        val result = service.getGlobalInsights()

        assertEquals(1, result.totalProcessedFiles)
        assertEquals(1.0, result.averageUserRating)
        assertEquals(0L, result.totalTokensUsed)
        assertEquals(0.0, result.estimatedCostUsd)
        assertEquals(1, result.fileProcessingModelDistribution["llama-3.3"])
    }

    @Test
    fun `getGlobalInsights should support score parsing for text and nested object values`() {
        enqueueJson(
            """
            {
              "data": [
                {
                  "id": "trace-1",
                  "timestamp": "2026-03-27T09:10:00Z",
                  "metadata": {"filename": "doc-1.pdf", "model": "llama-3.3"},
                  "scores": [{"name": "ai_metadata_user_validation", "value": "1"}]
                },
                {
                  "id": "trace-2",
                  "timestamp": "2026-03-27T09:09:00Z",
                  "metadata": {"filename": "doc-2.pdf", "model": "llama-3.3"},
                  "scores": [{"name": "ai_metadata_user_validation", "value": {"value": 0.5}}]
                },
                {
                  "id": "trace-3",
                  "timestamp": "2026-03-27T09:08:00Z",
                  "metadata": {"filename": "doc-3.pdf", "model": "llama-3.3"},
                  "scores": []
                }
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )
        enqueueJson("{\"data\":[],\"meta\":{\"page\":1,\"totalPages\":1}}")

        val result = service.getGlobalInsights()

        assertEquals(3, result.totalProcessedFiles)
        assertEquals(0.75, result.averageUserRating)
    }

    @Test
    fun `getGlobalInsights should parse token fallbacks from usageDetails tokenUsage and legacy fields`() {
        enqueueJson(
            """
            {
              "data": [
                {"id": "trace-1", "timestamp": "2026-03-27T09:10:00Z", "metadata": {"filename": "a", "model": "m"}},
                {"id": "trace-2", "timestamp": "2026-03-27T09:09:00Z", "metadata": {"filename": "b", "model": "m"}},
                {"id": "trace-3", "timestamp": "2026-03-27T09:08:00Z", "metadata": {"filename": "c", "model": "m"}},
                {"id": "trace-4", "timestamp": "2026-03-27T09:07:00Z", "metadata": {"filename": "d", "model": "m"}},
                {"id": "trace-5", "timestamp": "2026-03-27T09:06:00Z", "metadata": {"filename": "e", "model": "m"}}
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )

        enqueueJson(
            """
            {
              "data": [
                {"traceId": "trace-1", "usageDetails": {"total": 10}},
                {"traceId": "trace-2", "tokenUsage": {"input": 3, "output": 2}},
                {"traceId": "trace-3", "promptTokens": 7, "completionTokens": 1},
                {"traceId": "trace-4", "totalTokens": 9},
                {"traceId": "trace-5", "usage": {"input": 1, "output": 2}}
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )
        // Scores endpoint is requested because traces have no embedded scores.
        enqueueJson("{\"data\":[],\"meta\":{\"page\":1,\"totalPages\":1}}")

        val result = service.getGlobalInsights()

        assertEquals(35L, result.totalTokensUsed)
    }

    @Test
    fun `getGlobalInsights should paginate traces and observations and keep only top ten recent`() {
        val page1Traces = (1..100).joinToString(",") {
            "{\"id\":\"trace-$it\",\"timestamp\":\"2026-03-27T09:${"%02d".format(it % 60)}:00Z\",\"metadata\":{\"filename\":\"f-$it\",\"model\":\"m\"}}"
        }
        enqueueJson("{\"data\":[$page1Traces],\"meta\":{\"page\":1,\"totalPages\":2}}")

        enqueueJson(
            """
            {
              "data": [
                {"id": "trace-101", "timestamp": "2026-03-27T10:00:00Z", "metadata": {"filename": "f-101", "model": "m"}},
                {"id": "trace-102", "timestamp": "2026-03-27T10:01:00Z", "metadata": {"filename": "f-102", "model": "m"}}
              ],
              "meta": {"page": 2, "totalPages": 2}
            }
            """.trimIndent()
        )

        val page1Obs = (1..100).joinToString(",") {
            "{\"traceId\":\"trace-$it\",\"usage\":{\"total\":1}}"
        }
        enqueueJson("{\"data\":[$page1Obs],\"meta\":{\"page\":1,\"totalPages\":2}}")
        enqueueJson(
            """
            {
              "data": [
                {"traceId": "trace-101", "usage": {"total": 1}},
                {"traceId": "trace-102", "usage": {"total": 1}}
              ],
              "meta": {"page": 2, "totalPages": 2}
            }
            """.trimIndent()
        )
        enqueueJson("{\"data\":[],\"meta\":{\"page\":1,\"totalPages\":1}}")

        val result = service.getGlobalInsights()

        assertEquals(102, result.totalProcessedFiles)
        assertEquals(102L, result.totalTokensUsed)
        assertEquals(10, result.fileProcessingRecentActivity.size)
        assertEquals("trace-102", result.fileProcessingRecentActivity.first().traceId)
    }

    @Test
    fun `getGlobalInsights should ignore blank trace ids and unknown observation trace ids`() {
        enqueueJson(
            """
            {
              "data": [
                {"id": "", "timestamp": "2026-03-27T09:10:00Z", "metadata": {"filename": "blank", "model": "m"}},
                {"id": "trace-1", "timestamp": "2026-03-27T09:09:00Z", "metadata": {"filename": "ok", "model": "m"}}
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )
        enqueueJson(
            """
            {
              "data": [
                {"traceId": "trace-1", "usage": {"total": 7}},
                {"traceId": "trace-not-in-list", "usage": {"total": 999}}
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )
        enqueueJson("{\"data\":[],\"meta\":{\"page\":1,\"totalPages\":1}}")

        val result = service.getGlobalInsights()

        assertEquals(1, result.totalProcessedFiles)
        assertEquals(7L, result.totalTokensUsed)
    }

    @Test
    fun `getGlobalInsights should expose rag source files with chunk counts`() {
        enqueueJson(
            """
            {
              "data": [
                {
                  "id": "trace-rag-1",
                  "name": "rag-chat-user",
                  "timestamp": "2026-03-27T11:10:00Z",
                  "metadata": {
                    "service": "rag-chat",
                    "status": "COMPLETED",
                    "userName": "alice"
                  },
                  "output": {"totalChunksFound": 3}
                }
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )

        enqueueJson(
            """
            {
              "data": [
                {
                  "traceId": "trace-rag-1",
                  "model": "llama-3.3",
                  "usage": {"total": 15},
                  "output": {
                    "sources": [
                      {"fileName": "Spec.pdf", "fileVersionId": "v1", "chunkIndex": 0},
                      {"fileName": "Spec.pdf", "fileVersionId": "v1", "chunkIndex": 1},
                      {"fileName": "Roadmap.docx", "fileVersionId": "v2", "chunkIndex": 0}
                    ]
                  }
                }
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )
        enqueueJson("{\"data\":[],\"meta\":{\"page\":1,\"totalPages\":1}}")

        val result = service.getGlobalInsights()

        val rag = result.ragChatRecentActivity.first()
        assertEquals("#1 (3 chunks)", rag.fileName)
        assertEquals(2, rag.ragSources?.size)
        assertEquals("Spec.pdf", rag.ragSources?.first()?.fileName)
        assertEquals(2, rag.ragSources?.first()?.chunkCount)
    }

    @Test
    fun `getGlobalInsights should expose prompt and ai response details for file processing and rag`() {
        enqueueJson(
            """
            {
              "data": [
                {
                  "id": "trace-file-1",
                  "name": "ai-file-processing-trace-file-1",
                  "timestamp": "2026-03-27T12:10:00Z",
                  "metadata": {
                    "service": "file-processing",
                    "filename": "policy.pdf",
                    "status": "COMPLETED",
                    "model": "llama-3.3"
                  }
                },
                {
                  "id": "trace-rag-1",
                  "name": "rag-chat-user",
                  "timestamp": "2026-03-27T12:09:00Z",
                  "metadata": {
                    "service": "rag-chat",
                    "status": "COMPLETED",
                    "model": "llama-3.3"
                  }
                }
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )

        enqueueJson(
            """
            {
              "data": [
                {
                  "traceId": "trace-file-1",
                  "usage": {"total": 42},
                  "input": {"prompts": {"user": "Analyze this policy document"}},
                  "output": {
                    "summary": "Policy summary",
                    "tags": ["policy", "security"],
                    "sensitivity": "INTERNAL"
                  }
                },
                {
                  "traceId": "trace-rag-1",
                  "usage": {"total": 15},
                  "input": {"prompt": "Use only retrieved chunks to answer"},
                  "output": {"answer": "According to policy.pdf, yes."}
                }
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )
        enqueueJson("{\"data\":[],\"meta\":{\"page\":1,\"totalPages\":1}}")

        val result = service.getGlobalInsights()

        val fileActivity = result.fileProcessingRecentActivity.first()
        assertEquals("Analyze this policy document", fileActivity.prompt)
        assertEquals(fileActivity.aiResponse?.contains("\"summary\""), true)

        val ragActivity = result.ragChatRecentActivity.first()
        assertEquals("Use only retrieved chunks to answer", ragActivity.prompt)
        assertEquals("According to policy.pdf, yes.", ragActivity.aiResponse)
    }

    @Test
    fun `getGlobalInsights should filter traces by since`() {
        enqueueJson(
            """
            {
              "data": [
                {
                  "id": "trace-old",
                  "timestamp": "2026-03-27T09:00:00Z",
                  "metadata": {"filename": "old.pdf", "status": "COMPLETED", "model": "llama-3.3"},
                  "scores": [{"name": "ai_metadata_user_validation", "value": 0.0}]
                },
                {
                  "id": "trace-new",
                  "timestamp": "2026-03-27T11:00:00Z",
                  "metadata": {"filename": "new.pdf", "status": "COMPLETED", "model": "gpt-4o-mini"},
                  "scores": [{"name": "ai_metadata_user_validation", "value": 1.0}]
                }
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )

        enqueueJson(
            """
            {
              "data": [
                {"traceId": "trace-old", "usage": {"total": 40}},
                {"traceId": "trace-new", "usage": {"total": 60}}
              ],
              "meta": {"page": 1, "totalPages": 1}
            }
            """.trimIndent()
        )

        val result = service.getGlobalInsights(Instant.parse("2026-03-27T10:00:00Z"))

        assertEquals(1, result.totalProcessedFiles)
        assertEquals(1.0, result.averageUserRating)
        assertEquals(60L, result.totalTokensUsed)
        assertEquals("trace-new", result.fileProcessingRecentActivity.first().traceId)
        assertEquals(null, result.fileProcessingModelDistribution["llama-3.3"])
        assertEquals(1, result.fileProcessingModelDistribution["gpt-4o-mini"])
    }

    private fun enqueueJson(body: String, statusCode: Int = 200) {
        mockWebServer.enqueue(
            MockResponse()
                .setResponseCode(statusCode)
                .setHeader("Content-Type", "application/json")
                .setBody(body)
        )
    }
}
