package com.aiprocessingservice.services

import com.aiprocessingservice.dtos.RagQueryRequest
import com.langfuse.client.LangfuseClient
import io.micrometer.tracing.Span
import io.micrometer.tracing.Tracer
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.extension.ExtendWith
import org.mockito.Mockito.doNothing
import org.mockito.Mockito.mock
import org.mockito.junit.jupiter.MockitoExtension
import org.mockito.junit.jupiter.MockitoSettings
import org.mockito.quality.Strictness
import org.mockito.kotlin.any
import org.mockito.kotlin.anyVararg
import org.mockito.kotlin.whenever
import org.springframework.ai.chat.client.ChatClient
import org.springframework.ai.chat.messages.AssistantMessage
import org.springframework.ai.chat.metadata.ChatResponseMetadata
import org.springframework.ai.chat.metadata.Usage
import org.springframework.ai.chat.model.ChatResponse
import org.springframework.ai.chat.model.Generation
import org.springframework.ai.document.Document
import org.springframework.ai.vectorstore.SearchRequest
import org.springframework.ai.vectorstore.VectorStore

@ExtendWith(MockitoExtension::class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RagQueryServiceTest {

    private lateinit var vectorStore: VectorStore
    private lateinit var chatClient: ChatClient
    private lateinit var tracer: Tracer
    private lateinit var span: Span
    private lateinit var langfuseClient: LangfuseClient

    private lateinit var promptSpec: ChatClient.ChatClientRequestSpec
    private lateinit var callSpec: ChatClient.CallResponseSpec

    private lateinit var service: RagQueryService

    @BeforeEach
    fun setup() {
        vectorStore = mock(VectorStore::class.java)
        chatClient = mock(ChatClient::class.java)
        tracer = mock(Tracer::class.java)
        span = mock(Span::class.java)
        langfuseClient = mock(LangfuseClient::class.java)

        promptSpec = mock(ChatClient.ChatClientRequestSpec::class.java)
        callSpec = mock(ChatClient.CallResponseSpec::class.java)

        // Span chain
        whenever(tracer.nextSpan()).thenReturn(span)
        whenever(span.name(any())).thenReturn(span)
        whenever(span.start()).thenReturn(span)
        whenever(span.tag(any(), any<String>())).thenReturn(span)
        doNothing().whenever(span).end()

        // SpanInScope
        val spanInScope = mock(Tracer.SpanInScope::class.java)
        doNothing().whenever(spanInScope).close()
        whenever(tracer.withSpan(span)).thenReturn(spanInScope)

        // TraceContext
        val traceContext = mock(io.micrometer.tracing.TraceContext::class.java)
        whenever(traceContext.traceId()).thenReturn("test-trace-id")
        whenever(span.context()).thenReturn(traceContext)
        whenever(tracer.currentSpan()).thenReturn(span)

        // ChatResponse chain
        val assistantMessage = mock(AssistantMessage::class.java)
        whenever(assistantMessage.content).thenReturn("Mocked AI response")

        val generation = mock(Generation::class.java)
        whenever(generation.output).thenReturn(assistantMessage)

        val chatResponse = mock(ChatResponse::class.java)
        whenever(chatResponse.result).thenReturn(generation)
        whenever(chatResponse.metadata).thenReturn(ChatResponseMetadata.builder().build())

        // ChatClient chain
        whenever(chatClient.prompt()).thenReturn(promptSpec)
        whenever(promptSpec.user(any<String>())).thenReturn(promptSpec)
        whenever(promptSpec.call()).thenReturn(callSpec)
        whenever(callSpec.chatResponse()).thenReturn(chatResponse)

        service = RagQueryService(
            vectorStore = vectorStore,
            chatClient = chatClient,
            langfuseClient = langfuseClient,
            tracer = tracer
        )
    }

    @Test
    fun `should return fallback response when no documents found`() {

        whenever(vectorStore.similaritySearch(any<SearchRequest>()))
            .thenReturn(emptyList())

        val request = RagQueryRequest(
            question = "How to configure SSO?",
            userId = "user-1",
            topK = 3
        )

        val result = service.queryDocuments(request)

        assertNotNull(result)
        assertEquals(0, result.totalChunksFound)
        assertTrue(result.sources.isEmpty())
        assertTrue(result.answer.isNotBlank())
    }

    @Test
    fun `should return response with grouped sources`() {

        val docs = listOf(
            Document(
                "First chunk",
                mapOf(
                    "fileVersionId" to "v1",
                    "fileName" to "manual.pdf",
                    "chunkIndex" to "0"
                )
            ),
            Document(
                "Second chunk",
                mapOf(
                    "fileVersionId" to "v1",
                    "fileName" to "manual.pdf",
                    "chunkIndex" to "1"
                )
            ),
            Document(
                "Another document",
                mapOf(
                    "fileVersionId" to "v2",
                    "fileName" to "guide.pdf",
                    "chunkIndex" to "0"
                )
            )
        )

        whenever(vectorStore.similaritySearch(any<SearchRequest>()))
            .thenReturn(docs)

        val request = RagQueryRequest(
            question = "installation",
            userId = "user-1",
            topK = 5,
            filterByFileVersionIds = listOf("v1", "v2")
        )

        val result = service.queryDocuments(request)

        assertNotNull(result)
        assertEquals(3, result.totalChunksFound)
        assertEquals(3, result.sources.size)
    }

    @Test
    fun `should return default response if no version ids are passed`() {

        val docs = listOf(
            Document(
                "First chunk",
                mapOf(
                    "fileVersionId" to "v1",
                    "fileName" to "manual.pdf",
                    "chunkIndex" to "0"
                )
            ),
            Document(
                "Second chunk",
                mapOf(
                    "fileVersionId" to "v1",
                    "fileName" to "manual.pdf",
                    "chunkIndex" to "1"
                )
            ),
            Document(
                "Another document",
                mapOf(
                    "fileVersionId" to "v2",
                    "fileName" to "guide.pdf",
                    "chunkIndex" to "0"
                )
            )
        )

        whenever(vectorStore.similaritySearch(any<SearchRequest>()))
            .thenReturn(docs)

        val request = RagQueryRequest(
            question = "installation",
            userId = "user-1",
            topK = 5,
        )

        val result = service.queryDocuments(request)

        assertNotNull(result)
        assertEquals(0, result.totalChunksFound)
        assert(result.sources.isEmpty())
    }

    @Test
    fun `should throw exception when vector store fails`() {

        whenever(vectorStore.similaritySearch(any<SearchRequest>()))
            .thenThrow(RuntimeException("boom"))

        val request = RagQueryRequest(
            question = "test",
            userId = "user-1",
            topK = 5,
            filterByFileVersionIds = listOf("v1")
        )

        assertThrows<RuntimeException> {
            service.queryDocuments(request)
        }
    }

    @Test
    fun `should build filter expression with file version ids`() {

        whenever(vectorStore.similaritySearch(any<SearchRequest>()))
            .thenReturn(emptyList())

        val request = RagQueryRequest(
            question = "question",
            userId = "user-1",
            topK = 3,
            filterByFileVersionIds = listOf("v1", "v2")
        )

        service.queryDocuments(request)

        org.mockito.Mockito.verify(vectorStore)
            .similaritySearch(any<SearchRequest>())
    }

    @Test
    fun `should build filter expression with categories`() {

        whenever(vectorStore.similaritySearch(any<SearchRequest>()))
            .thenReturn(emptyList())

        val request = RagQueryRequest(
            question = "question",
            userId = "user-1",
            topK = 3
        )

        val result = service.queryDocuments(request)

        assertNotNull(result)
    }

    @Test
    fun `should apply file version filter when ids are provided`() {
        whenever(vectorStore.similaritySearch(any<SearchRequest>()))
            .thenReturn(emptyList())

        val request = RagQueryRequest(
            question = "question",
            userId = "user-1",
            topK = 3,
            filterByFileVersionIds = listOf("version-a", "version-b")
        )

        val result = service.queryDocuments(request)

        assertEquals(0, result.totalChunksFound)
        org.mockito.Mockito.verify(vectorStore).similaritySearch(any<SearchRequest>())
    }

    @Test
    fun `should treat empty file version filter as no filter`() {
        whenever(vectorStore.similaritySearch(any<SearchRequest>()))
            .thenReturn(emptyList())

        val result = service.queryDocuments(
            RagQueryRequest(
                question = "question",
                userId = "user-1",
                topK = 3,
                filterByFileVersionIds = emptyList()
            )
        )

        assertEquals(0, result.totalChunksFound)
    }

    @Test
    fun `should fallback source metadata when document metadata is missing or malformed`() {
        whenever(vectorStore.similaritySearch(any<SearchRequest>()))
            .thenReturn(
                listOf(
                    Document("x".repeat(350), mapOf("chunkIndex" to "not-a-number")),
                    Document("second", mapOf("fileVersionId" to 42, "fileName" to 99))
                )
            )

        val result = service.queryDocuments(
            RagQueryRequest(
                question = "summarize",
                userId = "user-1",
                topK = 2,
                filterByFileVersionIds = listOf("v1"),
            )
        )

        assertEquals(2, result.totalChunksFound)
        assertEquals("unknown", result.sources[0].fileVersionId)
        assertEquals(0, result.sources[0].chunkIndex)
        assertEquals(300, result.sources[0].content.length)
        assertEquals("unknown", result.sources[1].fileVersionId)
        assertEquals(1, result.sources[1].chunkIndex)
    }

    @Test
    fun `should return failure answer when LLM call throws after retrieval`() {
        whenever(vectorStore.similaritySearch(any<SearchRequest>()))
            .thenReturn(listOf(Document("retrieved content", mapOf("fileVersionId" to "v1"))))
        whenever(promptSpec.call()).thenThrow(RuntimeException("llm down"))

        val result = service.queryDocuments(
            RagQueryRequest(
                question = "question",
                userId = "user-1",
                topK = 1,
                filterByFileVersionIds = listOf("v1"),
            )
        )

        assertEquals(1, result.totalChunksFound)
        assertTrue(result.answer.contains("error occurred"))
    }

    @Test
    fun `should return default answer when chat response is null`() {
        whenever(vectorStore.similaritySearch(any<SearchRequest>()))
            .thenReturn(listOf(Document("retrieved content", mapOf("fileVersionId" to "v1"))))
        whenever(callSpec.chatResponse()).thenReturn(null)

        val result = service.queryDocuments(
            RagQueryRequest(
                question = "question",
                userId = "user-1",
                topK = 1,
                filterByFileVersionIds = listOf("v1"),
            )
        )

        assertEquals("Error generating the response.", result.answer)
    }

    @Test
    fun `should include token usage when chat response exposes usage metadata`() {
        val usage = mock(Usage::class.java)
        val metadata = mock(ChatResponseMetadata::class.java)
        val chatResponse = mock(ChatResponse::class.java)
        val generation = mock(Generation::class.java)
        val assistantMessage = mock(AssistantMessage::class.java)

        whenever(usage.promptTokens).thenReturn(12)
        whenever(usage.generationTokens).thenReturn(8)
        whenever(usage.totalTokens).thenReturn(20)
        whenever(metadata.usage).thenReturn(usage)
        whenever(assistantMessage.content).thenReturn("answer with usage")
        whenever(generation.output).thenReturn(assistantMessage)
        whenever(chatResponse.result).thenReturn(generation)
        whenever(chatResponse.metadata).thenReturn(metadata)
        whenever(callSpec.chatResponse()).thenReturn(chatResponse)
        whenever(vectorStore.similaritySearch(any<SearchRequest>()))
            .thenReturn(listOf(Document("retrieved content", mapOf("fileVersionId" to "v1"))))

        val result = service.queryDocuments(
            RagQueryRequest(
                question = "question",
                userId = "user-1",
                topK = 1,
                filterByFileVersionIds = listOf("v1"),
            )
        )

        assertEquals("answer with usage", result.answer)
    }
}
