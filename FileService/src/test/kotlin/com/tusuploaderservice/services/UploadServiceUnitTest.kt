package com.tusuploaderservice.services

import com.fasterxml.jackson.databind.ObjectMapper
import com.tusuploaderservice.config.TusProperties
import com.tusuploaderservice.config.MinIOProperties
import com.tusuploaderservice.exceptions.*
import com.tusuploaderservice.dtos.UserDTO
import com.tusuploaderservice.models.File
import com.tusuploaderservice.models.FileShare
import com.tusuploaderservice.models.Permission
import com.tusuploaderservice.models.Upload
import com.tusuploaderservice.models.UploadStatus
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.repositories.FileShareRepository
import com.tusuploaderservice.repositories.FileVersionRepository
import com.tusuploaderservice.repositories.FilesOutboxEventsRepository
import com.tusuploaderservice.repositories.UploadRepository
import io.mockk.*
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import java.security.MessageDigest
import java.util.*
import io.micrometer.tracing.Tracer
import com.tusuploaderservice.security.TestSecurityContext


class UploadServiceUnitTest {

    private lateinit var tusProperties: TusProperties
    private lateinit var minioProperties: MinIOProperties
    private lateinit var uploadRepository: UploadRepository
    private lateinit var fileRepository: FileRepository
    private lateinit var outboxRepository: FilesOutboxEventsRepository
    private lateinit var fileVersionRepository: FileVersionRepository
    private lateinit var fileShareRepository: FileShareRepository
    private lateinit var storageService: StorageService
    private lateinit var userDetailServiceClient: UserDetailServiceClient
    private lateinit var kafkaTemplate: KafkaTemplate<String, Any>
    private lateinit var objectMapper: ObjectMapper
    private lateinit var tracer: Tracer
    private lateinit var uploadService: UploadService

    private val testUploadId = UUID.randomUUID()
    private val testFileId = UUID.randomUUID()

    @BeforeEach
    fun setup() {
        tusProperties = mockk(relaxed = true)
        minioProperties = mockk(relaxed = true)
        uploadRepository = mockk()
        fileRepository = mockk()
        fileVersionRepository = mockk()
        fileShareRepository = mockk()
        storageService = mockk()
        userDetailServiceClient = mockk()
        kafkaTemplate = mockk(relaxed = true)
        outboxRepository = mockk()
        objectMapper = ObjectMapper()
        tracer = mockk(relaxed = true)
        
        every { tusProperties.maxSize } returns 10485760L // 10MB
        every { tusProperties.supportedVersion } returns "1.0.0"
        every { tusProperties.supportedVersions } returns listOf("1.0.0")
        every { tusProperties.uploadTtlDays } returns 1L
        every { tusProperties.chunkSize } returns 1024L

        uploadService = UploadService(
            tusProperties,
            uploadRepository,
            fileRepository,
            fileVersionRepository,
            fileShareRepository,
            storageService,
            userDetailServiceClient,
            outboxRepository,
            objectMapper,
            tracer
        )
        
        // Setup security context with mock JWT
        val jwt = Jwt.withTokenValue("test-token")
            .header("alg", "none")
            .claim("sub", "owner-123")
            .claim("realm_access", mapOf("roles" to listOf("admin", "manager", "staff")))
            .build()
        val authorities = listOf(SimpleGrantedAuthority("ROLE_ADMIN"), SimpleGrantedAuthority("ROLE_MANAGER"), SimpleGrantedAuthority("ROLE_STAFF"))
        val authentication = JwtAuthenticationToken(jwt, authorities)
        SecurityContextHolder.getContext().authentication = authentication
    }

    @AfterEach
    fun tearDown() {
        clearAllMocks()
        SecurityContextHolder.clearContext()
    }

    @Test
    fun `parseMetadata should correctly parse base64 encoded metadata`() {
        // Given
        val filename = "test.txt"
        val contentType = "text/plain"
        val filenameBase64 = Base64.getEncoder().encodeToString(filename.toByteArray())
        val contentTypeBase64 = Base64.getEncoder().encodeToString(contentType.toByteArray())
        val metadataHeader = "filename $filenameBase64,contentType $contentTypeBase64"

        // When
        val result = uploadService.parseMetadata(metadataHeader)

        // Then
        assertEquals(2, result.size)
        assertEquals(filename, result["filename"])
        assertEquals(contentType, result["contentType"])
    }

    @Test
    fun `parseMetadata should return empty map for empty header`() {
        // Given
        val metadataHeader = ""

        // When
        val result = uploadService.parseMetadata(metadataHeader)

        // Then
        assertTrue(result.isEmpty())
    }

    @Test
    fun `parseMetadata should handle multiple metadata fields`() {
        // Given
        val filename = "document.pdf"
        val contentType = "application/pdf"
        val checksum = "abc123"
        val filenameBase64 = Base64.getEncoder().encodeToString(filename.toByteArray())
        val contentTypeBase64 = Base64.getEncoder().encodeToString(contentType.toByteArray())
        val checksumBase64 = Base64.getEncoder().encodeToString(checksum.toByteArray())
        val metadataHeader = "filename $filenameBase64,contentType $contentTypeBase64,checksum $checksumBase64"

        // When
        val result = uploadService.parseMetadata(metadataHeader)

        // Then
        assertEquals(3, result.size)
        assertEquals(filename, result["filename"])
        assertEquals(contentType, result["contentType"])
        assertEquals(checksum, result["checksum"])
    }

    @Test
    fun `findUploadById should return upload when it exists`() {
        // Given
        val upload = Upload(
            id = testUploadId,
            status = UploadStatus.PENDING,
            size = 1000L,
            metaFileName = "test.txt",
            ownerId = "owner-123"
        )
        every { uploadRepository.findById(testUploadId) } returns Optional.of(upload)

        // When
        val result = uploadService.findUploadById(testUploadId.toString())

        // Then
        assertNotNull(result)
        assertEquals(testUploadId, result.id)
        assertEquals(UploadStatus.PENDING, result.status)
        verify(exactly = 1) { uploadRepository.findById(testUploadId) }
    }

    @Test
    fun `findUploadById should throw exception when upload does not exist`() {
        // Given
        every { uploadRepository.findById(testUploadId) } returns Optional.empty()

        // When/Then
        assertThrows<UploadNotFoundException> {
            uploadService.findUploadById(testUploadId.toString())
        }
        verify(exactly = 1) { uploadRepository.findById(testUploadId) }
    }

    @Test
    fun `findAllUploads should return list of all uploads`() {
        // Given
        val upload1 = Upload(id = UUID.randomUUID(), status = UploadStatus.PENDING, size = 1000L, ownerId = "owner-123", department = "Engineering")
        val upload2 = Upload(id = UUID.randomUUID(), status = UploadStatus.COMPLETED, size = 2000L, ownerId = "owner-123", department = "Engineering")
        every { uploadRepository.findAll() } returns listOf(upload1, upload2)

        // When
        val result = uploadService.findAllUploads()

        // Then
        assertEquals(2, result.size)
        verify(exactly = 1) { uploadRepository.findAll() }
    }

    @Test
    fun `createUploadWithValidation should throw exception when length is missing`() {
        // Given
        val metadataHeader = "filename ${Base64.getEncoder().encodeToString("test.txt".toByteArray())}"

        // When/Then
        assertThrows<UploadLengthMissingException> {
            uploadService.createUploadWithValidation(null, metadataHeader, "1.0.0", null)
        }
    }

    @Test
    fun `createUploadWithValidation should throw exception when file size exceeds max`() {
        // Given
        val tooLargeSize = 20485760L // 20MB, exceeds 10MB limit
        val metadataHeader = "filename ${Base64.getEncoder().encodeToString("test.txt".toByteArray())}"

        // When/Then
        assertThrows<UploadTooLargeException> {
            uploadService.createUploadWithValidation(tooLargeSize, metadataHeader, "1.0.0", null)
        }
    }

    @Test
    fun `createUploadWithValidation should throw exception for unsupported TUS version`() {
        // Given
        val validSize = 1000L
        val metadataHeader = "filename ${Base64.getEncoder().encodeToString("test.txt".toByteArray())}"
        val unsupportedVersion = "2.0.0"

        // When/Then
        assertThrows<TusVersionNotSupportedException> {
            uploadService.createUploadWithValidation(validSize, metadataHeader, unsupportedVersion, null)
        }
    }

    @Test
    fun `createUploadWithValidation should throw exception when filename is missing`() {
        // Given
        val validSize = 1000L
        val metadataHeader = "contentType ${Base64.getEncoder().encodeToString("text/plain".toByteArray())}"

        // When/Then
        assertThrows<InvalidUploadMetadataException> {
            uploadService.createUploadWithValidation(validSize, metadataHeader, "1.0.0", null)
        }
    }

    @Test
    fun `softDeleteUpload should mark upload as deleted`() {
        // Given
        val upload = Upload(
            id = testUploadId,
            status = UploadStatus.COMPLETED,
            size = 1000L,
            metaFileName = "test.txt",
            tempObjectKey = "uploads/${testUploadId}/temp",
            ownerId = "owner-123"
        )
        every { uploadRepository.findById(testUploadId) } returns Optional.of(upload)
        every { uploadRepository.delete(any<Upload>()) } just Runs
        every { storageService.deleteUploadData(testUploadId) } just Runs

        // When
        uploadService.deleteUpload(testUploadId.toString())

        // Then
        verify(exactly = 1) { uploadRepository.findById(testUploadId) }
        verify(exactly = 1) { uploadRepository.delete(any<Upload>()) }
        verify(exactly = 1) { storageService.deleteUploadData(testUploadId) }
    }

    @Test
    fun `softDeleteUpload should throw exception when upload does not exist`() {
        // Given
        every { uploadRepository.findById(testUploadId) } returns Optional.empty()

        // When/Then
        assertThrows<UploadNotFoundException> {
            uploadService.deleteUpload(testUploadId.toString())
        }
        verify(exactly = 1) { uploadRepository.findById(testUploadId) }
        verify(exactly = 0) { uploadRepository.save(any()) }
    }

    @Test
    fun `deleteUpload should delete upload and its storage objects`() {
        // Given
        val upload = Upload(
            id = testUploadId,
            status = UploadStatus.PENDING,
            size = 1000L,
            metaFileName = "test.txt",
            tempObjectKey = "uploads/${testUploadId}/temp",
            ownerId = "owner-123"
        )
        every { uploadRepository.findById(testUploadId) } returns Optional.of(upload)
        every { uploadRepository.delete(any<Upload>()) } just Runs
        every { storageService.deleteUploadData(any<UUID>()) } just Runs

        // When
        uploadService.deleteUpload(testUploadId.toString())

        // Then
        verify(exactly = 1) { uploadRepository.findById(testUploadId) }
        verify(exactly = 1) { uploadRepository.delete(any<Upload>()) }
        verify(exactly = 1) { storageService.deleteUploadData(testUploadId) }
    }

    @Test
    fun `deleteUpload should throw exception when upload does not exist`() {
        // Given
        every { uploadRepository.findById(testUploadId) } returns Optional.empty()

        // When/Then
        assertThrows<UploadNotFoundException> {
            uploadService.deleteUpload(testUploadId.toString())
        }
        verify(exactly = 1) { uploadRepository.findById(testUploadId) }
        verify(exactly = 0) { uploadRepository.delete(any<Upload>()) }
    }

    @Test
    fun `parseMetadata should handle malformed metadata gracefully`() {
        // Given
        val malformedMetadata = "filename,contentType text/plain"

        // When
        val result = uploadService.parseMetadata(malformedMetadata)

        // Then
        // Should not throw exception, may return partial or empty result
        assertNotNull(result)
    }

    @Test
    fun `findUploadById should throw exception for invalid UUID format`() {
        // Given
        val invalidId = "not-a-uuid"

        // When/Then
        assertThrows<PersistenceException> {
            uploadService.findUploadById(invalidId)
        }
    }

    @Test
    fun `parseMetadata should skip invalid base64 blank keys and malformed entries`() {
        val validValue = Base64.getEncoder().encodeToString("ok.txt".toByteArray())

        val result = uploadService.parseMetadata("filename $validValue, bad !!!, novalue,  $validValue, empty ")

        assertEquals(mapOf("filename" to "ok.txt"), result)
    }

    @Test
    fun `appendChunk should accept partial chunk with valid checksum and move upload to uploading`() {
        val bytes = "hello".toByteArray()
        val checksum = Base64.getEncoder().encodeToString(MessageDigest.getInstance("sha1").digest(bytes))
        val upload = Upload(
            id = testUploadId,
            status = UploadStatus.PENDING,
            size = 20L,
            totalOffset = 0L,
            metaFileName = "partial.txt",
            ownerId = "owner-123"
        )

        every { uploadRepository.findById(testUploadId) } returns Optional.of(upload)
        every { storageService.putChunkObject(testUploadId, 1, any(), bytes.size.toLong(), any()) } just Runs
        every { uploadRepository.save(any()) } answers { firstArg() }

        val newOffset = uploadService.appendChunk(testUploadId.toString(), 0L, bytes, "sha1 $checksum")

        assertEquals(bytes.size.toLong(), newOffset)
        assertEquals(UploadStatus.UPLOADING, upload.status)
        verify { uploadRepository.save(match { it.totalOffset == bytes.size.toLong() }) }
    }

    @Test
    fun `appendChunk should reject chunk that exceeds declared size`() {
        val upload = Upload(
            id = testUploadId,
            status = UploadStatus.PENDING,
            size = 3L,
            totalOffset = 0L,
            metaFileName = "too-large.txt",
            ownerId = "owner-123"
        )

        every { uploadRepository.findById(testUploadId) } returns Optional.of(upload)

        assertThrows<UploadTooLargeException> {
            uploadService.appendChunk(testUploadId.toString(), 0L, "hello".toByteArray())
        }
        verify(exactly = 0) { storageService.putChunkObject(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `appendChunk should ignore malformed checksum header and still append`() {
        val bytes = "abc".toByteArray()
        val upload = Upload(
            id = testUploadId,
            status = UploadStatus.UPLOADING,
            size = 10L,
            totalOffset = 2L,
            metaFileName = "malformed-checksum.txt",
            ownerId = "owner-123"
        )

        every { uploadRepository.findById(testUploadId) } returns Optional.of(upload)
        every { storageService.putChunkObject(testUploadId, 1, any(), bytes.size.toLong(), any()) } just Runs
        every { uploadRepository.save(any()) } answers { firstArg() }

        val newOffset = uploadService.appendChunk(testUploadId.toString(), 2L, bytes, "sha1")

        assertEquals(5L, newOffset)
    }

    @Test
    fun `appendChunk should mark upload failed when storage write fails`() {
        val bytes = "abc".toByteArray()
        val upload = Upload(
            id = testUploadId,
            status = UploadStatus.PENDING,
            size = 10L,
            totalOffset = 0L,
            metaFileName = "storage-fails.txt",
            ownerId = "owner-123"
        )

        every { uploadRepository.findById(testUploadId) } returns Optional.of(upload)
        every { storageService.putChunkObject(testUploadId, 1, any(), bytes.size.toLong(), any()) } throws StorageWriteException("boom")
        every { uploadRepository.save(any()) } answers { firstArg() }

        assertThrows<StorageWriteException> {
            uploadService.appendChunk(testUploadId.toString(), 0L, bytes)
        }
        assertEquals(UploadStatus.FAILED, upload.status)
        verify { uploadRepository.save(match { it.status == UploadStatus.FAILED }) }
    }

    @Test
    fun `createUploadWithValidation should allow manager to upload version for same department`() {
        val fileId = UUID.randomUUID()
        val file = File(
            id = fileId,
            ownerId = UUID.randomUUID().toString(),
            department = "Engineering",
            latestFilename = "doc.txt"
        )
        val metadataHeader = "filename ${Base64.getEncoder().encodeToString("new.doc".toByteArray())}"

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { userDetailServiceClient.getUserById(any()) } returns UserDTO(
            id = UUID.fromString("7a81627d-9d6d-4dfc-bcd7-32255e64be50"),
            email = "manager@test.com",
            department = "Engineering",
            organization = "Test Org",
            fullName = "Manager",
            role = com.tusuploaderservice.dtos.Role.MANAGER,
            deleted = false
        )
        every { uploadRepository.save(any()) } answers {
            firstArg<Upload>().apply { id = UUID.randomUUID() }
        }

        TestSecurityContext.setUser("7a81627d-9d6d-4dfc-bcd7-32255e64be50", roles = listOf("manager"))

        val upload = uploadService.createUploadWithValidation(100L, metadataHeader, "1.0.0", fileId.toString())

        assertEquals(file, upload.targetFile)
        assertEquals("new.doc", upload.metaFileName)
    }

    @Test
    fun `createUploadWithValidation should allow write share to upload version`() {
        val fileId = UUID.randomUUID()
        val sharedUserId = UUID.randomUUID().toString()
        val file = File(
            id = fileId,
            ownerId = UUID.randomUUID().toString(),
            department = "Other",
            latestFilename = "doc.txt"
        )
        val share = FileShare(file = file, sharedWith = sharedUserId, permission = Permission.WRITE)
        val metadataHeader = "filename ${Base64.getEncoder().encodeToString("shared.doc".toByteArray())}"

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { fileShareRepository.findByFileIdAndSharedWith(fileId, sharedUserId) } returns share
        every { uploadRepository.save(any()) } answers {
            firstArg<Upload>().apply { id = UUID.randomUUID() }
        }

        TestSecurityContext.setUser(sharedUserId, roles = listOf("staff"))

        val upload = uploadService.createUploadWithValidation(100L, metadataHeader, "1.0.0", fileId.toString())

        assertEquals(file, upload.targetFile)
    }

    @Test
    fun `createUploadWithValidation should deny version upload when share lookup fails`() {
        val fileId = UUID.randomUUID()
        val userId = UUID.randomUUID().toString()
        val file = File(
            id = fileId,
            ownerId = UUID.randomUUID().toString(),
            department = "Other",
            latestFilename = "doc.txt"
        )
        val metadataHeader = "filename ${Base64.getEncoder().encodeToString("denied.doc".toByteArray())}"

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { fileShareRepository.findByFileIdAndSharedWith(fileId, userId) } throws RuntimeException("db down")

        TestSecurityContext.setUser(userId, roles = listOf("staff"))

        assertThrows<AccessDeniedException> {
            uploadService.createUploadWithValidation(100L, metadataHeader, "1.0.0", fileId.toString())
        }
        verify(exactly = 0) { uploadRepository.save(any()) }
    }
}
