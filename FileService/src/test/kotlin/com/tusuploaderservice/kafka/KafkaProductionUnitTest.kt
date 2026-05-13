package com.tusuploaderservice.kafka

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.tusuploaderservice.dtos.AiMetadataRequestDTO
import com.tusuploaderservice.dtos.FileUploadedEventDTO
import com.tusuploaderservice.models.AiProcessingStatus
import com.tusuploaderservice.models.File
import com.tusuploaderservice.models.FileVersion
import com.tusuploaderservice.models.FilesOutboxEvents
import com.tusuploaderservice.models.SensitivityLevel
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.repositories.FileShareRepository
import com.tusuploaderservice.repositories.FilesOutboxEventsRepository
import com.tusuploaderservice.services.AIProcessingServiceClient
import com.tusuploaderservice.services.FileService
import com.tusuploaderservice.services.StorageService
import com.tusuploaderservice.services.UploadService
import com.tusuploaderservice.services.UserDetailServiceClient
import com.tusuploaderservice.security.TestSecurityContext
import io.mockk.*
import io.micrometer.tracing.Tracer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.kafka.support.SendResult
import java.util.*
import java.util.concurrent.CompletableFuture
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class KafkaProductionUnitTest {

    private lateinit var uploadService: UploadService
    private lateinit var storageService: StorageService
    private lateinit var fileRepository: FileRepository
    private lateinit var userDetailServiceClient: UserDetailServiceClient
    private lateinit var fileShareRepository: FileShareRepository
    private lateinit var kafkaTemplate: KafkaTemplate<String, Any>
    private lateinit var objectMapper: ObjectMapper
    private lateinit var outboxRepository: FilesOutboxEventsRepository
    private lateinit var aiProcessingServiceClient: AIProcessingServiceClient
    private lateinit var fileService: FileService
    private lateinit var tracer: Tracer

    private val testFileId = UUID.randomUUID()
    private val testVersionId = UUID.randomUUID()
    private val testOwnerId = "00000000-0000-0000-0000-000000000001"

    @BeforeEach
    fun setup() {
        uploadService = mockk()
        storageService = mockk()
        fileRepository = mockk()
        userDetailServiceClient = mockk()
        fileShareRepository = mockk()
        kafkaTemplate = mockk(relaxed = true)
        objectMapper = ObjectMapper()
        outboxRepository = mockk()
        aiProcessingServiceClient = mockk()
        tracer = mockk(relaxed = true)

        every { userDetailServiceClient.getUserById(any()) } returns null

        fileService = FileService(
            storageService,
            fileRepository,
            userDetailServiceClient,
            fileShareRepository,
            outboxRepository,
            objectMapper,
            aiProcessingServiceClient,
            tracer
        )

        TestSecurityContext.setUser(
            userId = testOwnerId,
            roles = listOf("ADMIN")
        )
    }

    @AfterEach
    fun tearDown() {
        clearAllMocks()
        TestSecurityContext.clear()
    }

    @Test
    fun `retryAiProcessing should publish Kafka event when AI processing is retried`() {
        val fileVersion = FileVersion(
            id = testVersionId,
            versionNumber = 1,
            objectKey = "files/test-file",
            filename = "test-document.txt",
            contentType = "text/plain",
            size = 1000L,
            checksum = "abc123",
            aiProcessingStatus = AiProcessingStatus.FAILED,
            aiErrorMessage = "Previous processing failed"
        )
        val file = File(
            id = testFileId,
            ownerId = testOwnerId,
            currentVersion = fileVersion,
            latestFilename = "test-document.txt",
            latestContentType = "text/plain",
            latestSize = 1000L,
            latestChecksum = "abc123"
        )

        val sendResultFuture = CompletableFuture<SendResult<String, Any>>()
        sendResultFuture.complete(mockk(relaxed = true))

        every { fileRepository.findById(testFileId) } returns Optional.of(file)
        every { fileRepository.save(any()) } answers { firstArg() }
        every { outboxRepository.save(any()) } answers { firstArg() }

        val result = fileService.retryAiProcessing(testFileId.toString())

        verify(exactly = 1) {
            outboxRepository.save(match<FilesOutboxEvents> { event ->
                event.type == "FILE_REPROCESS_REQUESTED" &&
                event.payload.contains(testFileId.toString()) &&
                event.payload.contains(testVersionId.toString())
            })
        }
        assertEquals(AiProcessingStatus.PENDING, result.status)
    }

    @Test
    fun `retryAiProcessing should set status to PENDING before publishing event`() {
        val fileVersion = FileVersion(
            id = testVersionId,
            versionNumber = 1,
            objectKey = "files/test-file",
            filename = "retry-test.txt",
            contentType = "text/plain",
            size = 500L,
            checksum = "def456",
            aiProcessingStatus = AiProcessingStatus.FAILED
        )
        val file = File(
            id = testFileId,
            ownerId = testOwnerId,
            currentVersion = fileVersion
        )

        val sendResultFuture = CompletableFuture<SendResult<String, Any>>()
        sendResultFuture.complete(mockk(relaxed = true))

        every { fileRepository.findById(testFileId) } returns Optional.of(file)
        every { fileRepository.save(any()) } answers {
            val savedFile = firstArg<File>()
            assertEquals(AiProcessingStatus.PENDING, savedFile.currentVersion?.aiProcessingStatus)
            savedFile
        }
        every { outboxRepository.save(any()) } answers { firstArg() }

        fileService.retryAiProcessing(testFileId.toString())

        verify(exactly = 1) { fileRepository.save(any()) }
        verify(exactly = 1) { outboxRepository.save(match<FilesOutboxEvents> { it.type == "FILE_REPROCESS_REQUESTED" }) }
    }

    @Test
    fun `retryAiProcessing should include correct event payload`() {
        val fileVersion = FileVersion(
            id = testVersionId,
            versionNumber = 1,
            objectKey = "files/important-doc",
            filename = "important-document.md",
            contentType = "text/markdown",
            size = 2000L,
            checksum = "ghi789",
            aiProcessingStatus = AiProcessingStatus.FAILED
        )
        val file = File(
            id = testFileId,
            ownerId = testOwnerId,
            currentVersion = fileVersion
        )

        val capturedOutbox = slot<FilesOutboxEvents>()

        every { fileRepository.findById(testFileId) } returns Optional.of(file)
        every { fileRepository.save(any()) } answers { firstArg() }
        every { outboxRepository.save(capture(capturedOutbox)) } answers { firstArg() }

        fileService.retryAiProcessing(testFileId.toString())

        assertNotNull(capturedOutbox.captured)
        val kotlinMapper = jacksonObjectMapper()
        val payload = kotlinMapper.readValue(capturedOutbox.captured.payload, FileUploadedEventDTO::class.java)
        assertEquals(testFileId, payload.fileId)
        assertEquals(testVersionId, payload.fileVersionId)
        assertEquals(UUID.fromString(testOwnerId), payload.ownerUserId)
        assertEquals("important-document.md", payload.filename)
        assertEquals("text/markdown", payload.contentType)
    }

    @Test
    fun `retryAiProcessing should clear error message on retry`() {
        val fileVersion = FileVersion(
            id = testVersionId,
            versionNumber = 1,
            objectKey = "files/test",
            filename = "test.txt",
            contentType = "text/plain",
            size = 100L,
            checksum = "abc",
            aiProcessingStatus = AiProcessingStatus.FAILED,
            aiErrorMessage = "Previous error message",
            aiSummary = "Old summary",
            aiTags = "old,tags"
        )
        val file = File(
            id = testFileId,
            ownerId = testOwnerId,
            currentVersion = fileVersion
        )

        val sendResultFuture = CompletableFuture<SendResult<String, Any>>()
        sendResultFuture.complete(mockk(relaxed = true))

        every { fileRepository.findById(testFileId) } returns Optional.of(file)
        every { fileRepository.save(any()) } answers {
            val savedFile = firstArg<File>()
            assertEquals(null, savedFile.currentVersion?.aiErrorMessage)
            savedFile
        }
        every { outboxRepository.save(any()) } answers { firstArg() }

        fileService.retryAiProcessing(testFileId.toString())

        verify(exactly = 1) { fileRepository.save(any()) }
    }

    @Test
    fun `updateAiMetadata should update file version with AI results`() {
        val fileVersion = FileVersion(
            id = testVersionId,
            versionNumber = 1,
            objectKey = "files/test",
            filename = "test.txt",
            contentType = "text/plain",
            size = 100L,
            checksum = "abc",
            aiProcessingStatus = AiProcessingStatus.PENDING
        )
        val file = File(
            id = testFileId,
            ownerId = testOwnerId,
            currentVersion = fileVersion
        )

        val aiMetadataRequest = AiMetadataRequestDTO(
            status = AiProcessingStatus.COMPLETED,
            summary = "This is a test document about programming.",
            tags = listOf("programming", "test", "document"),
            sensitivity = SensitivityLevel.INTERNAL
        )

        TestSecurityContext.setUser(
            userId = "ai-service-user",
            roles = listOf("AI-WORKER")
        )

        every { fileRepository.findById(testFileId) } returns Optional.of(file)
        every { fileRepository.save(any()) } answers { firstArg() }

        val result = fileService.updateAiMetadata(testFileId.toString(), aiMetadataRequest)

        assertEquals(AiProcessingStatus.COMPLETED, result.status)
        assertEquals("This is a test document about programming.", result.summary)
        assertEquals(listOf("programming", "test", "document"), result.tags)
        assertEquals(SensitivityLevel.INTERNAL, result.sensitivity)

        verify(exactly = 1) { fileRepository.save(any()) }
    }

    @Test
    fun `updateAiMetadata should handle FAILED status with error message`() {
        val fileVersion = FileVersion(
            id = testVersionId,
            versionNumber = 1,
            objectKey = "files/test",
            filename = "test.txt",
            contentType = "text/plain",
            size = 100L,
            checksum = "abc",
            aiProcessingStatus = AiProcessingStatus.PENDING
        )
        val file = File(
            id = testFileId,
            ownerId = testOwnerId,
            currentVersion = fileVersion
        )

        val aiMetadataRequest = AiMetadataRequestDTO(
            status = AiProcessingStatus.FAILED,
            errorMessage = "LLM service unavailable after 3 retries"
        )

        TestSecurityContext.setUser(
            userId = "ai-service-user",
            roles = listOf("AI-WORKER")
        )

        every { fileRepository.findById(testFileId) } returns Optional.of(file)
        every { fileRepository.save(any()) } answers { firstArg() }

        val result = fileService.updateAiMetadata(testFileId.toString(), aiMetadataRequest)

        assertEquals(AiProcessingStatus.FAILED, result.status)
        assertEquals("LLM service unavailable after 3 retries", result.errorMessage)
    }

    @Test
    fun `updateAiMetadata should handle UNSUPPORTED status`() {
        val fileVersion = FileVersion(
            id = testVersionId,
            versionNumber = 1,
            objectKey = "files/image",
            filename = "photo.jpg",
            contentType = "image/jpeg",
            size = 50000L,
            checksum = "img123",
            aiProcessingStatus = AiProcessingStatus.PENDING
        )
        val file = File(
            id = testFileId,
            ownerId = testOwnerId,
            currentVersion = fileVersion
        )

        val aiMetadataRequest = AiMetadataRequestDTO(
            status = AiProcessingStatus.UNSUPPORTED,
            errorMessage = "Content type 'image/jpeg' is not supported for AI processing"
        )

        TestSecurityContext.setUser(
            userId = "ai-service-user",
            roles = listOf("AI-WORKER")
        )

        every { fileRepository.findById(testFileId) } returns Optional.of(file)
        every { fileRepository.save(any()) } answers { firstArg() }

        val result = fileService.updateAiMetadata(testFileId.toString(), aiMetadataRequest)

        assertEquals(AiProcessingStatus.UNSUPPORTED, result.status)
        assertEquals("Content type 'image/jpeg' is not supported for AI processing", result.errorMessage)
    }
}