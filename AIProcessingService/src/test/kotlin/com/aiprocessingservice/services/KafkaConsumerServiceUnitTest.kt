package com.aiprocessingservice.services

import com.aiprocessingservice.config.RetryConfig
import com.aiprocessingservice.dtos.AiEventTrigger
import com.aiprocessingservice.dtos.AiMetadataRequestDTO
import com.aiprocessingservice.dtos.AiProcessingStatus
import com.aiprocessingservice.dtos.FileUploadedEventDTO
import com.aiprocessingservice.dtos.SensitivityLevel
import com.aiprocessingservice.models.EventType
import com.langfuse.client.LangfuseClient
import com.langfuse.client.resources.ingestion.IngestionClient
import com.langfuse.client.resources.ingestion.types.IngestionResponse
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.micrometer.tracing.Tracer
import org.apache.poi.xwpf.usermodel.XWPFDocument
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.core.ParameterizedTypeReference
import org.springframework.http.MediaType
import org.springframework.web.reactive.function.client.WebClient
import reactor.core.publisher.Flux
import reactor.core.publisher.Mono
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.test.assertEquals

class KafkaConsumerServiceUnitTest {

    private lateinit var webClient: WebClient
    private lateinit var requestBodyUriSpec: WebClient.RequestBodyUriSpec
    private lateinit var requestBodySpec: WebClient.RequestBodySpec
    private lateinit var requestHeadersSpec: WebClient.RequestHeadersSpec<*>
    private lateinit var downloadResponseSpec: WebClient.ResponseSpec
    private lateinit var postResponseSpec: WebClient.ResponseSpec
    private lateinit var getRequestHeadersUriSpec: WebClient.RequestHeadersUriSpec<*>
    private lateinit var getRequestHeadersSpec: WebClient.RequestHeadersSpec<*>

    private lateinit var documentAiService: DocumentAiService
    private lateinit var embeddingAsyncService: EmbeddingAsyncService
    private lateinit var videoProcessingService: VideoProcessingService
    private lateinit var langfuseClient: LangfuseClient
    private lateinit var ingestionClient: IngestionClient
    private lateinit var ingestionResponse: IngestionResponse
    private lateinit var retryConfig: RetryConfig
    private lateinit var monitoringService: PipelineMonitoringService
    private lateinit var kafkaConsumerService: KafkaConsumerService
    private lateinit var tracer: Tracer

    private val fileServiceUrl = "http://localhost:8081"

    @BeforeEach
    fun setup() {
        webClient = mockk(relaxed = true)
        requestBodyUriSpec = mockk(relaxed = true)
        requestBodySpec = mockk(relaxed = true)
        requestHeadersSpec = mockk(relaxed = true)
        downloadResponseSpec = mockk(relaxed = true)
        postResponseSpec = mockk(relaxed = true)
        getRequestHeadersUriSpec = mockk(relaxed = true)
        getRequestHeadersSpec = mockk(relaxed = true)

        documentAiService = mockk()
        embeddingAsyncService = mockk(relaxed = true)
        videoProcessingService = mockk(relaxed = true)
        langfuseClient = mockk()
        ingestionClient = mockk()
        ingestionResponse = mockk()
        tracer = mockk(relaxed = true)

        every { langfuseClient.ingestion() } returns ingestionClient
        every { ingestionClient.batch(any()) } returns ingestionResponse
        every { ingestionResponse.errors } returns emptyList()

        retryConfig = RetryConfig().apply {
            maxAttempts = 3
            initialDelayMs = 10
            maxDelayMs = 50
            multiplier = 2.0
        }
        monitoringService = mockk(relaxed = true)

        kafkaConsumerService = KafkaConsumerService(
            webClient = webClient,
            documentAiService = documentAiService,
            retryConfig = retryConfig,
            monitoringService = monitoringService,
            fileServiceUrl = fileServiceUrl,
            embeddingAsyncService = embeddingAsyncService,
            videoProcessingService = videoProcessingService,
            langfuseClient = langfuseClient,
            tracer = tracer,
        )
    }

    @AfterEach
    fun tearDown() {
        clearAllMocks()
    }

    @Test
    fun `consumeFileUploadEvent should process supported content type successfully`() {
        val event = createTestEvent(contentType = "text/plain")
        val fileContent = "Test document content"
        val aiMetadata = AiMetadataRequestDTO(
            status = AiProcessingStatus.COMPLETED,
            summary = "Test summary",
            tags = listOf("test", "document"),
            sensitivity = SensitivityLevel.INTERNAL
        )

        setupMockWebClientForDownload(fileContent.toByteArray())
        setupMockWebClientForMetadataPost()

        every { documentAiService.isContentTypeSupported("text/plain", any()) } returns true
        every {
            documentAiService.processDocument(fileContent, event.filename, event.fileId, null, null, any())
        } returns aiMetadata

        kafkaConsumerService.consumeFileUploadEvent(event)

        verify { documentAiService.isContentTypeSupported("text/plain", any()) }
        verify { documentAiService.processDocument(fileContent, event.filename, event.fileId, null, null, any()) }
        verify {
            monitoringService.recordEvent(
                fileId = event.fileId,
                fileVersionId = event.fileVersionId,
                ownerUserId = event.ownerUserId,
                traceId = any(),
                eventType = EventType.PROCESSING_STARTED,
            )
        }
        verify {
            monitoringService.recordEvent(
                fileId = event.fileId,
                fileVersionId = event.fileVersionId,
                ownerUserId = event.ownerUserId,
                traceId = any(),
                eventType = EventType.PROCESSING_COMPLETED,
                durationMs = any(),
            )
        }
    }

    @Test
    fun `consumeFileUploadEvent should skip unsupported content type`() {
        val event = createTestEvent(contentType = "application/octet-stream")
        val unsupportedResponse = AiMetadataRequestDTO(
            status = AiProcessingStatus.UNSUPPORTED,
            errorMessage = "Content type 'application/octet-stream' is not supported"
        )

        setupMockWebClientForMetadataPost()

        every { documentAiService.isContentTypeSupported("application/octet-stream", any()) } returns false
        every { documentAiService.createUnsupportedResponse("application/octet-stream") } returns unsupportedResponse

        kafkaConsumerService.consumeFileUploadEvent(event)

        verify { documentAiService.createUnsupportedResponse("application/octet-stream") }
        verify(exactly = 0) { documentAiService.processDocument(any(), any(), any(), any(), any(), any()) }
        verify {
            monitoringService.recordEvent(
                fileId = event.fileId,
                fileVersionId = event.fileVersionId,
                ownerUserId = event.ownerUserId,
                traceId = any(),
                eventType = EventType.UNSUPPORTED_TYPE,
            )
        }
    }

    @Test
    fun `consumeFileUploadEvent should forward feedback on REPROCESS trigger`() {
        val event = createTestEvent(trigger = AiEventTrigger.REPROCESS, feedback = "Rifai con tag piu specifici")
        val fileContent = "Reprocess me"
        val aiMetadata = AiMetadataRequestDTO(
            status = AiProcessingStatus.COMPLETED,
            summary = "updated",
            tags = listOf("updated"),
            sensitivity = SensitivityLevel.INTERNAL,
        )

        setupMockWebClientForDownload(fileContent.toByteArray())
        setupMockWebClientForMetadataPost()

        every { documentAiService.isContentTypeSupported(event.contentType, any()) } returns true
        every {
            documentAiService.processDocument(fileContent, event.filename, event.fileId, event.feedback, null, any())
        } returns aiMetadata

        kafkaConsumerService.consumeFileUploadEvent(event)

        verify {
            documentAiService.processDocument(fileContent, event.filename, event.fileId, "Rifai con tag piu specifici", null, any())
        }
    }

    @Test
    fun `consumeFileUploadEvent should send Langfuse score for VALIDATE trigger`() {
        val event = createTestEvent(trigger = AiEventTrigger.VALIDATE, validationAccepted = true, feedback = "corretto")

        kafkaConsumerService.consumeFileUploadEvent(event)

        verify(exactly = 1) { ingestionClient.batch(any()) }
        verify(exactly = 0) { documentAiService.isContentTypeSupported(any(), any()) }
    }

    @Test
    fun `consumeFileUploadEvent should ignore VALIDATE trigger without decision`() {
        val event = createTestEvent(trigger = AiEventTrigger.VALIDATE, validationAccepted = null)

        kafkaConsumerService.consumeFileUploadEvent(event)

        verify(exactly = 0) { ingestionClient.batch(any()) }
        verify(exactly = 0) { documentAiService.isContentTypeSupported(any(), any()) }
    }

    @Test
    fun `consumeFileUploadEvent should retry on AI processing failure`() {
        val event = createTestEvent()
        val fileContent = "Test content"
        val failedResponse = AiMetadataRequestDTO(
            status = AiProcessingStatus.FAILED,
            errorMessage = "LLM processing failed"
        )
        val successResponse = AiMetadataRequestDTO(
            status = AiProcessingStatus.COMPLETED,
            summary = "Test summary",
            tags = listOf("test"),
            sensitivity = SensitivityLevel.PUBLIC
        )

        setupMockWebClientForDownload(fileContent.toByteArray())
        setupMockWebClientForMetadataPost()

        every { documentAiService.isContentTypeSupported(event.contentType, any()) } returns true
        every {
            documentAiService.processDocument(fileContent, event.filename, event.fileId, null, null, any())
        } returnsMany listOf(failedResponse, failedResponse, successResponse)

        kafkaConsumerService.consumeFileUploadEvent(event)

        verify(exactly = 3) {
            documentAiService.processDocument(fileContent, event.filename, event.fileId, null, null, any())
        }
        verify(exactly = 2) {
            monitoringService.recordEvent(
                fileId = event.fileId,
                fileVersionId = event.fileVersionId,
                ownerUserId = event.ownerUserId,
                traceId = any(),
                eventType = EventType.RETRY_ATTEMPTED,
                attemptNumber = any(),
                durationMs = any(),
                errorMessage = any(),
                errorDetails = any()
            )
        }
        assertEquals(AiProcessingStatus.COMPLETED, successResponse.status)
    }

    @Test
    fun `consumeFileUploadEvent should record download failure without retry`() {
        val event = createTestEvent()

        setupMockWebClientForDownloadError()
        setupMockWebClientForMetadataPost()

        every { documentAiService.isContentTypeSupported(event.contentType, any()) } returns true

        kafkaConsumerService.consumeFileUploadEvent(event)

        verify(exactly = 0) {
            documentAiService.processDocument(any(), any(), any(), any(), any(), any())
        }
        verify(exactly = 0) {
            monitoringService.recordEvent(
                fileId = event.fileId,
                fileVersionId = event.fileVersionId,
                ownerUserId = event.ownerUserId,
                eventType = EventType.RETRY_ATTEMPTED,
                attemptNumber = any(),
                durationMs = any(),
                errorMessage = any(),
                errorDetails = any()
            )
        }
        verify {
            monitoringService.recordEvent(
                fileId = event.fileId,
                fileVersionId = event.fileVersionId,
                ownerUserId = event.ownerUserId,
                traceId = any(),
                eventType = EventType.DOWNLOAD_FAILED,
                errorMessage = any(),
                errorDetails = any(),
            )
        }
    }

    @Test
    fun `consumeFileUploadEvent should extract DOCX text and process document`() {
        val event = createTestEvent(
            contentType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            filename = "report.docx",
        )
        val docxBytes = createDocxBytes()
        val aiMetadata = AiMetadataRequestDTO(
            status = AiProcessingStatus.COMPLETED,
            summary = "Docx summary",
            tags = listOf("docx"),
            sensitivity = SensitivityLevel.CONFIDENTIAL,
        )

        setupMockWebClientForDownload(docxBytes)
        setupMockWebClientForMetadataPost()

        every { documentAiService.isContentTypeSupported(event.contentType, event.filename) } returns true
        every {
            documentAiService.processDocument(
                match { it.contains("Quarterly report") && it.contains("Budget") },
                event.filename,
                event.fileId,
                null,
                null,
                any(),
            )
        } returns aiMetadata

        kafkaConsumerService.consumeFileUploadEvent(event)

        verify {
            documentAiService.processDocument(
                match { it.contains("Quarterly report") && it.contains("Budget") },
                event.filename,
                event.fileId,
                null,
                null,
                any(),
            )
        }
    }

    @Test
    fun `consumeFileUploadEvent should process video frames when extraction succeeds`() {
        val event = createTestEvent(contentType = "video/mp4", filename = "demo.mp4")
        val fileBytes = "fake-video".toByteArray()
        val frames = listOf("frame-1".toByteArray(), "frame-2".toByteArray())
        val aiMetadata = AiMetadataRequestDTO(
            status = AiProcessingStatus.COMPLETED,
            summary = "Video summary",
            tags = listOf("video"),
            sensitivity = SensitivityLevel.INTERNAL,
        )

        setupMockWebClientForDownload(fileBytes)
        setupMockWebClientForMetadataPost()

        every { documentAiService.isContentTypeSupported(event.contentType, event.filename) } returns true
        every { videoProcessingService.extractMultipleFrames(fileBytes) } returns frames
        every {
            documentAiService.processVideoFrames(frames, event.filename, event.fileId, null, null, any())
        } returns aiMetadata

        kafkaConsumerService.consumeFileUploadEvent(event)

        verify { videoProcessingService.extractMultipleFrames(fileBytes) }
        verify { documentAiService.processVideoFrames(frames, event.filename, event.fileId, null, null, any()) }
    }

    @Test
    fun `consumeFileUploadEvent should mark video as failed when no frames are extracted`() {
        retryConfig.maxAttempts = 1
        val event = createTestEvent(contentType = "video/mp4", filename = "empty-video.mp4")
        val fileBytes = "fake-video".toByteArray()

        setupMockWebClientForDownload(fileBytes)
        setupMockWebClientForMetadataPost()

        every { documentAiService.isContentTypeSupported(event.contentType, event.filename) } returns true
        every { videoProcessingService.extractMultipleFrames(fileBytes) } returns emptyList()

        kafkaConsumerService.consumeFileUploadEvent(event)

        verify(exactly = 0) {
            documentAiService.processVideoFrames(any(), any(), any(), any(), any(), any())
        }
        verify {
            monitoringService.recordEvent(
                fileId = event.fileId,
                fileVersionId = event.fileVersionId,
                ownerUserId = event.ownerUserId,
                traceId = any(),
                eventType = EventType.RETRY_EXHAUSTED,
                attemptNumber = 1,
                errorMessage = match { it.contains("Frame extraction failed") },
            )
        }
    }

    @Test
    fun `consumeFileUploadEvent should fail after max attempts when AI keeps failing`() {
        retryConfig.maxAttempts = 1
        val event = createTestEvent()
        val fileContent = "content that fails"
        val failedResponse = AiMetadataRequestDTO(
            status = AiProcessingStatus.FAILED,
            errorMessage = "model unavailable",
        )

        setupMockWebClientForDownload(fileContent.toByteArray())
        setupMockWebClientForMetadataPost()

        every { documentAiService.isContentTypeSupported(event.contentType, event.filename) } returns true
        every {
            documentAiService.processDocument(fileContent, event.filename, event.fileId, null, null, any())
        } returns failedResponse

        kafkaConsumerService.consumeFileUploadEvent(event)

        verify {
            monitoringService.recordEvent(
                fileId = event.fileId,
                fileVersionId = event.fileVersionId,
                ownerUserId = event.ownerUserId,
                traceId = any(),
                eventType = EventType.RETRY_EXHAUSTED,
                attemptNumber = 1,
                errorMessage = match { it.contains("model unavailable") },
            )
        }
    }

    private fun createTestEvent(
        contentType: String = "text/plain",
        filename: String = "test-document.txt",
        trigger: AiEventTrigger = AiEventTrigger.UPLOAD,
        validationAccepted: Boolean? = null,
        feedback: String? = null,
    ): FileUploadedEventDTO {
        return FileUploadedEventDTO(
            fileVersionId = UUID.randomUUID(),
            fileId = UUID.randomUUID(),
            ownerUserId = UUID.randomUUID(),
            filename = filename,
            contentType = contentType,
            trigger = trigger,
            validationAccepted = validationAccepted,
            feedback = feedback,
            actorUserId = UUID.randomUUID(),
        )
    }

    private fun setupMockWebClientForDownload(content: ByteArray) {
        val builderMock = mockk<WebClient.Builder>(relaxed = true)
        val builtClient = mockk<WebClient>(relaxed = true)

        every { webClient.mutate() } returns builderMock
        every { builderMock.codecs(any()) } returns builderMock
        every { builderMock.build() } returns builtClient
        every { builtClient.get() } returns getRequestHeadersUriSpec
        every { getRequestHeadersUriSpec.uri(any<String>()) } returns getRequestHeadersSpec
        every { getRequestHeadersSpec.retrieve() } returns downloadResponseSpec
        every { downloadResponseSpec.bodyToMono(ByteArray::class.java) } returns Mono.just(content)
        every { downloadResponseSpec.bodyToMono(any<ParameterizedTypeReference<ByteArray>>()) } returns Mono.just(content)
    }


    private fun setupMockWebClientForMetadataPost() {
        every { webClient.post() } returns requestBodyUriSpec
        every { requestBodyUriSpec.uri(any<String>()) } returns requestBodySpec
        every { requestBodySpec.contentType(MediaType.APPLICATION_JSON) } returns requestBodySpec
        every { requestBodySpec.bodyValue(any()) } returns requestHeadersSpec
        every { requestHeadersSpec.retrieve() } returns postResponseSpec
        every { postResponseSpec.bodyToMono(String::class.java) } returns Mono.just("OK")
        every { postResponseSpec.bodyToMono(any<ParameterizedTypeReference<String>>()) } returns Mono.just("OK")
    }

    private fun setupMockWebClientForDownloadError() {
        val builderMock = mockk<WebClient.Builder>(relaxed = true)
        val builtClient = mockk<WebClient>(relaxed = true)

        every { webClient.mutate() } returns builderMock
        every { builderMock.codecs(any()) } returns builderMock
        every { builderMock.build() } returns builtClient
        every { builtClient.get() } returns getRequestHeadersUriSpec
        every { getRequestHeadersUriSpec.uri(any<String>()) } returns getRequestHeadersSpec
        every { getRequestHeadersSpec.retrieve() } returns downloadResponseSpec
        every { downloadResponseSpec.bodyToMono(ByteArray::class.java) } returns Mono.error(RuntimeException("download boom"))
        every { downloadResponseSpec.bodyToMono(any<ParameterizedTypeReference<ByteArray>>()) } returns Mono.error(RuntimeException("download boom"))
        every { downloadResponseSpec.bodyToFlux(ByteArray::class.java) } returns Flux.error(RuntimeException("download boom"))
    }

    private fun createDocxBytes(): ByteArray {
        val output = ByteArrayOutputStream()
        XWPFDocument().use { document ->
            document.createParagraph().createRun().setText("Quarterly report")
            val table = document.createTable(1, 1)
            table.getRow(0).getCell(0).text = "Budget"
            document.write(output)
        }
        return output.toByteArray()
    }
}
