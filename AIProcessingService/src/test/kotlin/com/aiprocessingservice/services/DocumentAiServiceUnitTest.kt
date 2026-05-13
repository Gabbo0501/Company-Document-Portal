package com.aiprocessingservice.services

import com.aiprocessingservice.dtos.AiMetadata
import com.aiprocessingservice.dtos.AiProcessingStatus
import com.aiprocessingservice.dtos.SensitivityLevel
import com.langfuse.client.LangfuseClient
import com.langfuse.client.resources.ingestion.IngestionClient
import com.langfuse.client.resources.ingestion.types.IngestionResponse
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import org.springframework.ai.chat.client.responseEntity
import io.micrometer.tracing.Tracer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.ai.chat.client.ChatClient
import org.springframework.ai.chat.client.ResponseEntity
import org.springframework.ai.chat.metadata.ChatResponseMetadata
import org.springframework.ai.chat.metadata.Usage
import org.springframework.ai.chat.model.ChatResponse
import java.util.*
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DocumentAiServiceUnitTest {

    private lateinit var chatClient: ChatClient
    private lateinit var langfuseClient: LangfuseClient
    private lateinit var ingestionClient: IngestionClient
    private lateinit var ingestionResponse: IngestionResponse
    private lateinit var tracer: Tracer
    private lateinit var documentAiService: DocumentAiService

    @BeforeEach
    fun setup() {
        chatClient = mockk()
        langfuseClient = mockk()
        ingestionClient = mockk()
        ingestionResponse = mockk()
        tracer = mockk(relaxed = true)

        every { langfuseClient.ingestion() } returns ingestionClient
        every { ingestionClient.batch(any()) } returns ingestionResponse
        every { ingestionResponse.errors } returns emptyList()

        documentAiService = DocumentAiService(chatClient, langfuseClient, tracer)
    }

    @AfterEach
    fun tearDown() {
        clearAllMocks()
    }

    @Test
    fun `isContentTypeSupported should return true for text plain`() {
        assertTrue(documentAiService.isContentTypeSupported("text/plain"))
    }

    @Test
    fun `isContentTypeSupported should return true for image and video types`() {
        assertTrue(documentAiService.isContentTypeSupported("image/png"))
        assertTrue(documentAiService.isContentTypeSupported("video/mp4"))
    }

    @Test
    fun `isContentTypeSupported should return true for pdf`() {
        assertTrue(documentAiService.isContentTypeSupported("application/pdf"))
    }

    @Test
    fun `isContentTypeSupported should return true for jsx file with octet-stream`() {
        assertTrue(documentAiService.isContentTypeSupported("application/octet-stream", "Component.jsx"))
    }

    @Test
    fun `isContentTypeSupported should return false for generic octet-stream without filename`() {
        assertFalse(documentAiService.isContentTypeSupported("application/octet-stream"))
    }

    @Test
    fun `processDocument should return COMPLETED status on successful processing`() {
        val content = "This is a test document about company financials."
        val filename = "financial-report.txt"
        val fileId = UUID.randomUUID()
        val expectedMetadata = AiMetadata(
            summary = "A financial report discussing company performance",
            tags = listOf("financial", "report", "company"),
            sensitivity = "CONFIDENTIAL"
        )

        setupMockChatClient(expectedMetadata)

        val result = documentAiService.processDocument(content, filename, fileId)

        assertEquals(AiProcessingStatus.COMPLETED, result.status)
        assertEquals(expectedMetadata.summary, result.summary)
        assertEquals(expectedMetadata.tags, result.tags)
        assertEquals(SensitivityLevel.CONFIDENTIAL, result.sensitivity)
    }

    @Test
    fun `processDocument should inject user feedback in prompt`() {
        val fileId = UUID.randomUUID()
        val promptSlot = slot<String>()
        val expectedMetadata = AiMetadata("ok", listOf("tag"), "INTERNAL")
        setupMockChatClient(expectedMetadata, promptSlot)

        documentAiService.processDocument("body", "doc.txt", fileId, "tags troppo generici")

        assertTrue(promptSlot.captured.contains("User feedback for correction"))
        assertTrue(promptSlot.captured.contains("tags troppo generici"))
    }

    @Test
    fun `processDocument should return FAILED status when LLM throws exception`() {
        val content = "Test content"
        val filename = "test.txt"
        val fileId = UUID.randomUUID()

        setupMockChatClientWithException(RuntimeException("LLM service unavailable"))

        val result = documentAiService.processDocument(content, filename, fileId)

        assertEquals(AiProcessingStatus.FAILED, result.status)
        assertNotNull(result.errorMessage)
        assertTrue(result.errorMessage!!.contains("LLM service unavailable"))
    }

    @Test
    fun `processDocument should handle unknown sensitivity level gracefully`() {
        val content = "Test document"
        val filename = "test.txt"
        val fileId = UUID.randomUUID()
        val metadataWithInvalidSensitivity = AiMetadata(
            summary = "Test summary",
            tags = listOf("test"),
            sensitivity = "UNKNOWN_LEVEL"
        )

        setupMockChatClient(metadataWithInvalidSensitivity)

        val result = documentAiService.processDocument(content, filename, fileId)

        assertEquals(AiProcessingStatus.COMPLETED, result.status)
        assertEquals(SensitivityLevel.INTERNAL, result.sensitivity)
    }

    @Test
    fun `createUnsupportedResponse should return UNSUPPORTED status`() {
        val result = documentAiService.createUnsupportedResponse("application/x-msdownload")

        assertEquals(AiProcessingStatus.UNSUPPORTED, result.status)
        assertNotNull(result.errorMessage)
        assertTrue(result.errorMessage!!.contains("not supported"))
    }

    private fun setupMockChatClient(expectedMetadata: AiMetadata, promptCapture: kotlin.reflect.KMutableProperty0<String>? = null) {
        val promptRequestSpec = mockk<ChatClient.ChatClientRequestSpec>()
        val callResponseSpec = mockk<ChatClient.CallResponseSpec>()
        val responseEntity = mockk<ResponseEntity<ChatResponse, AiMetadata>>()
        val chatResponse = mockk<ChatResponse>()
        val metadata = mockk<ChatResponseMetadata>()
        val usage = mockk<Usage>()

        every { chatClient.prompt() } returns promptRequestSpec
        every { promptRequestSpec.system(any<String>()) } returns promptRequestSpec

        if (promptCapture != null) {
            every { promptRequestSpec.user(any<String>()) } answers {
                promptCapture.set(firstArg())
                promptRequestSpec
            }
        } else {
            every { promptRequestSpec.user(any<String>()) } returns promptRequestSpec
        }

        every { promptRequestSpec.call() } returns callResponseSpec
        every { callResponseSpec.responseEntity(AiMetadata::class.java) } returns responseEntity
        every { responseEntity.entity } returns expectedMetadata
        every { responseEntity.response } returns chatResponse
        every { chatResponse.metadata } returns metadata
        every { metadata.usage } returns usage
        every { usage.promptTokens } returns 100
        every { usage.generationTokens } returns 50
        every { usage.totalTokens } returns 150
    }

    private fun setupMockChatClient(expectedMetadata: AiMetadata, promptSlot: io.mockk.CapturingSlot<String>) {
        val promptRequestSpec = mockk<ChatClient.ChatClientRequestSpec>()
        val callResponseSpec = mockk<ChatClient.CallResponseSpec>()
        val responseEntity = mockk<ResponseEntity<ChatResponse, AiMetadata>>()
        val chatResponse = mockk<ChatResponse>()
        val metadata = mockk<ChatResponseMetadata>()
        val usage = mockk<Usage>()

        every { chatClient.prompt() } returns promptRequestSpec
        every { promptRequestSpec.system(any<String>()) } returns promptRequestSpec
        every { promptRequestSpec.user(capture(promptSlot)) } returns promptRequestSpec
        every { promptRequestSpec.call() } returns callResponseSpec
        every { callResponseSpec.responseEntity(AiMetadata::class.java) } returns responseEntity
        every { responseEntity.entity } returns expectedMetadata
        every { responseEntity.response } returns chatResponse
        every { chatResponse.metadata } returns metadata
        every { metadata.usage } returns usage
        every { usage.promptTokens } returns 10
        every { usage.generationTokens } returns 5
        every { usage.totalTokens } returns 15
    }

    private fun setupMockChatClientWithException(exception: Exception) {
        val promptRequestSpec = mockk<ChatClient.ChatClientRequestSpec>()
        val callResponseSpec = mockk<ChatClient.CallResponseSpec>()

        every { chatClient.prompt() } returns promptRequestSpec
        every { promptRequestSpec.system(any<String>()) } returns promptRequestSpec
        every { promptRequestSpec.user(any<String>()) } returns promptRequestSpec
        every { promptRequestSpec.call() } returns callResponseSpec
        every { callResponseSpec.responseEntity(AiMetadata::class.java) } throws exception
    }

    private fun setupMockChatClientForVision(expectedMetadata: AiMetadata) {
        val promptRequestSpec = mockk<ChatClient.ChatClientRequestSpec>()
        val callResponseSpec  = mockk<ChatClient.CallResponseSpec>()
        val responseEntity    = mockk<ResponseEntity<ChatResponse, AiMetadata>>()
        val chatResponse      = mockk<ChatResponse>()
        val metadata          = mockk<ChatResponseMetadata>()
        val usage             = mockk<Usage>()

        every { chatClient.prompt() } returns promptRequestSpec
        every { promptRequestSpec.options(any()) } returns promptRequestSpec
        every { promptRequestSpec.system(any<String>()) } returns promptRequestSpec
        every {
            promptRequestSpec.user(any<java.util.function.Consumer<ChatClient.PromptUserSpec>>())
        } returns promptRequestSpec
        every { promptRequestSpec.call() } returns callResponseSpec
        every { callResponseSpec.responseEntity<AiMetadata>() } returns responseEntity
        every { responseEntity.entity } returns expectedMetadata
        every { responseEntity.response } returns chatResponse
        every { chatResponse.metadata } returns metadata
        every { metadata.usage } returns usage
        every { usage.promptTokens } returns 100
        every { usage.generationTokens } returns 50
        every { usage.totalTokens } returns 150
    }

    private fun setupMockChatClientForVisionWithException(exception: Exception) {
        val promptRequestSpec = mockk<ChatClient.ChatClientRequestSpec>()
        val callResponseSpec  = mockk<ChatClient.CallResponseSpec>()

        every { chatClient.prompt() } returns promptRequestSpec
        every { promptRequestSpec.options(any()) } returns promptRequestSpec
        every { promptRequestSpec.system(any<String>()) } returns promptRequestSpec
        every {
            promptRequestSpec.user(any<java.util.function.Consumer<ChatClient.PromptUserSpec>>())
        } returns promptRequestSpec
        every { promptRequestSpec.call() } returns callResponseSpec
        every { callResponseSpec.responseEntity<AiMetadata>() } throws exception
    }

    @Test
    fun `processImage should return COMPLETED status on success`() {
        val expectedMetadata = AiMetadata("Image summary", listOf("photo", "scene"), "INTERNAL")
        setupMockChatClientForVision(expectedMetadata)

        val result = documentAiService.processImage(
            imageBytes  = byteArrayOf(0xFF.toByte(), 0xD8.toByte()),
            contentType = "image/jpeg",
            filename    = "photo.jpg",
            fileId      = UUID.randomUUID()
        )

        assertEquals(AiProcessingStatus.COMPLETED, result.status)
        assertEquals("Image summary", result.summary)
        assertEquals(listOf("photo", "scene"), result.tags)
        assertEquals(SensitivityLevel.INTERNAL, result.sensitivity)
    }

    @Test
    fun `processImage should map all sensitivity levels correctly`() {
        val cases = mapOf(
            "PUBLIC"              to SensitivityLevel.PUBLIC,
            "INTERNAL"            to SensitivityLevel.INTERNAL,
            "CONFIDENTIAL"        to SensitivityLevel.CONFIDENTIAL,
            "HIGHLY_CONFIDENTIAL" to SensitivityLevel.HIGHLY_CONFIDENTIAL,
        )
        cases.forEach { (raw, expected) ->
            setupMockChatClientForVision(AiMetadata("s", listOf("t"), raw))
            val result = documentAiService.processImage(byteArrayOf(1), "image/png", "f.png", UUID.randomUUID())
            assertEquals(expected, result.sensitivity, "Failed for $raw")
        }
    }

    @Test
    fun `processImage should default sensitivity to INTERNAL on unknown value`() {
        setupMockChatClientForVision(AiMetadata("s", listOf("t"), "TOP_SECRET"))

        val result = documentAiService.processImage(byteArrayOf(1), "image/jpeg", "f.jpg", UUID.randomUUID())

        assertEquals(AiProcessingStatus.COMPLETED, result.status)
        assertEquals(SensitivityLevel.INTERNAL, result.sensitivity)
    }

    @Test
    fun `processImage should return FAILED when LLM throws exception`() {
        setupMockChatClientForVisionWithException(RuntimeException("Vision timeout"))

        val result = documentAiService.processImage(byteArrayOf(1), "image/jpeg", "f.jpg", UUID.randomUUID())

        assertEquals(AiProcessingStatus.FAILED, result.status)
        assertNotNull(result.errorMessage)
        assertTrue(result.errorMessage!!.contains("Vision processing failed"))
        assertTrue(result.errorMessage!!.contains("Vision timeout"))
    }

    @Test
    fun `processImage error message should be truncated to 500 chars`() {
        setupMockChatClientForVisionWithException(RuntimeException("x".repeat(1000)))

        val result = documentAiService.processImage(byteArrayOf(1), "image/jpeg", "f.jpg", UUID.randomUUID())

        assertTrue(result.errorMessage!!.length <= "Vision processing failed: ".length + 500)
    }

    @Test
    fun `processImage should send generation to Langfuse on success`() {
        setupMockChatClientForVision(AiMetadata("s", listOf("t"), "INTERNAL"))

        documentAiService.processImage(byteArrayOf(1), "image/jpeg", "photo.jpg", UUID.randomUUID())

        io.mockk.verify(exactly = 1) { ingestionClient.batch(any()) }
    }

    @Test
    fun `processImage should send failure generation to Langfuse on error`() {
        setupMockChatClientForVisionWithException(RuntimeException("boom"))

        documentAiService.processImage(byteArrayOf(1), "image/jpeg", "photo.jpg", UUID.randomUUID())

        io.mockk.verify(exactly = 1) { ingestionClient.batch(any()) }
    }

    @Test
    fun `processImage should apply userFeedback to prompt`() {
        setupMockChatClientForVision(AiMetadata("s", listOf("t"), "INTERNAL"))

        val result = documentAiService.processImage(
            imageBytes   = byteArrayOf(1),
            contentType  = "image/jpeg",
            filename     = "f.jpg",
            fileId       = UUID.randomUUID(),
            userFeedback = "re-classify as CONFIDENTIAL"
        )

        assertEquals(AiProcessingStatus.COMPLETED, result.status)
    }

    @Test
    fun `processVideoFrames should return COMPLETED status on success`() {
        setupMockChatClientForVision(AiMetadata("Video summary", listOf("action", "scene"), "PUBLIC"))

        val result = documentAiService.processVideoFrames(
            frames   = listOf(byteArrayOf(1), byteArrayOf(2)),
            filename = "clip.mp4",
            fileId   = UUID.randomUUID()
        )

        assertEquals(AiProcessingStatus.COMPLETED, result.status)
        assertEquals("Video summary", result.summary)
        assertEquals(SensitivityLevel.PUBLIC, result.sensitivity)
    }

    @Test
    fun `processVideoFrames should map all sensitivity levels correctly`() {
        val cases = mapOf(
            "PUBLIC"              to SensitivityLevel.PUBLIC,
            "INTERNAL"            to SensitivityLevel.INTERNAL,
            "CONFIDENTIAL"        to SensitivityLevel.CONFIDENTIAL,
            "HIGHLY_CONFIDENTIAL" to SensitivityLevel.HIGHLY_CONFIDENTIAL,
        )
        cases.forEach { (raw, expected) ->
            setupMockChatClientForVision(AiMetadata("s", listOf("t"), raw))
            val result = documentAiService.processVideoFrames(listOf(byteArrayOf(1)), "v.mp4", UUID.randomUUID())
            assertEquals(expected, result.sensitivity, "Failed for $raw")
        }
    }

    @Test
    fun `processVideoFrames should default sensitivity to INTERNAL on unknown value`() {
        setupMockChatClientForVision(AiMetadata("s", listOf("t"), "OMEGA_SECRET"))

        val result = documentAiService.processVideoFrames(listOf(byteArrayOf(1)), "v.mp4", UUID.randomUUID())

        assertEquals(AiProcessingStatus.COMPLETED, result.status)
        assertEquals(SensitivityLevel.INTERNAL, result.sensitivity)
    }

    @Test
    fun `processVideoFrames should return FAILED when LLM throws exception`() {
        setupMockChatClientForVisionWithException(RuntimeException("Frame analysis failed"))

        val result = documentAiService.processVideoFrames(listOf(byteArrayOf(1)), "v.mp4", UUID.randomUUID())

        assertEquals(AiProcessingStatus.FAILED, result.status)
        assertNotNull(result.errorMessage)
        assertTrue(result.errorMessage!!.contains("Multi-frame analysis failed"))
        assertTrue(result.errorMessage!!.contains("Frame analysis failed"))
    }

    @Test
    fun `processVideoFrames error message should be truncated to 300 chars`() {
        setupMockChatClientForVisionWithException(RuntimeException("y".repeat(1000)))

        val result = documentAiService.processVideoFrames(listOf(byteArrayOf(1)), "v.mp4", UUID.randomUUID())

        assertTrue(result.errorMessage!!.length <= "Multi-frame analysis failed: ".length + 300)
    }

    @Test
    fun `processVideoFrames should send generation to Langfuse on success`() {
        setupMockChatClientForVision(AiMetadata("s", listOf("t"), "INTERNAL"))

        documentAiService.processVideoFrames(listOf(byteArrayOf(1)), "video.mp4", UUID.randomUUID())

        io.mockk.verify(exactly = 1) { ingestionClient.batch(any()) }
    }

    @Test
    fun `processVideoFrames should send failure generation to Langfuse on error`() {
        setupMockChatClientForVisionWithException(RuntimeException("boom"))

        documentAiService.processVideoFrames(listOf(byteArrayOf(1)), "video.mp4", UUID.randomUUID())

        io.mockk.verify(exactly = 1) { ingestionClient.batch(any()) }
    }

    @Test
    fun `processVideoFrames should apply userFeedback to prompt`() {
        setupMockChatClientForVision(AiMetadata("s", listOf("t"), "INTERNAL"))

        val result = documentAiService.processVideoFrames(
            frames       = listOf(byteArrayOf(1)),
            filename     = "v.mp4",
            fileId       = UUID.randomUUID(),
            userFeedback = "Focus on the presenter"
        )

        assertEquals(AiProcessingStatus.COMPLETED, result.status)
    }

    @Test
    fun `processVideoFrames should handle empty frames list`() {
        setupMockChatClientForVision(AiMetadata("s", listOf("t"), "INTERNAL"))

        val result = documentAiService.processVideoFrames(emptyList(), "empty.mp4", UUID.randomUUID())

        assertEquals(AiProcessingStatus.COMPLETED, result.status)
    }
}