package com.tusuploaderservice.services

import com.fasterxml.jackson.databind.ObjectMapper
import com.tusuploaderservice.dtos.AiAnalysisReprocessRequestDTO
import com.tusuploaderservice.dtos.AiAnalysisValidateRequestDTO
import com.tusuploaderservice.dtos.AiDocumentSource
import com.tusuploaderservice.dtos.AiRagQueryRequest
import com.tusuploaderservice.dtos.AiRagQueryResponse
import com.tusuploaderservice.dtos.FileQueryRequest
import com.tusuploaderservice.dtos.FileQuery
import com.tusuploaderservice.dtos.Role
import com.tusuploaderservice.dtos.UserDTO
import com.tusuploaderservice.exceptions.AccessDeniedException
import com.tusuploaderservice.exceptions.FileNotFoundException
import com.tusuploaderservice.exceptions.PersistenceException
import com.tusuploaderservice.exceptions.StorageNotFoundException
import com.tusuploaderservice.models.AiProcessingStatus
import com.tusuploaderservice.models.File
import com.tusuploaderservice.models.FileShare
import com.tusuploaderservice.models.FileVersion
import com.tusuploaderservice.models.Permission
import com.tusuploaderservice.models.SensitivityLevel
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.repositories.FileShareRepository
import com.tusuploaderservice.repositories.FilesOutboxEventsRepository
import com.tusuploaderservice.security.TestSecurityContext
import io.mockk.*
import io.micrometer.tracing.Tracer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.assertThrows
import org.springframework.http.MediaType
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import java.io.ByteArrayInputStream
import java.util.Optional
import java.util.UUID

class FileServiceDownloadAndAiUnitTest {

    private lateinit var storageService: StorageService
    private lateinit var fileRepository: FileRepository
    private lateinit var userDetailServiceClient: UserDetailServiceClient
    private lateinit var fileShareRepository: FileShareRepository
    private lateinit var outboxRepository: FilesOutboxEventsRepository
    private lateinit var objectMapper: ObjectMapper
    private lateinit var aiProcessingServiceClient: AIProcessingServiceClient
    private lateinit var tracer: Tracer
    private lateinit var kafkaTemplate: KafkaTemplate<String, Any>

    private lateinit var fileService: FileService

    private val currentUserId = UUID.randomUUID().toString()
    private val otherUserId = UUID.randomUUID().toString()
    private val currentDept = "Engineering"
    private val testObjectKey = "files/test-file"

    @BeforeEach
    fun setup() {
        storageService = mockk(relaxed = true)
        fileRepository = mockk()
        userDetailServiceClient = mockk(relaxed = true)
        fileShareRepository = mockk()
        outboxRepository = mockk(relaxed = true)
        objectMapper = ObjectMapper()
        aiProcessingServiceClient = mockk(relaxed = true)
        tracer = mockk(relaxed = true)
        kafkaTemplate = mockk(relaxed = true)

        every { fileShareRepository.findBySharedWith(any()) } returns emptyList()

        fileService = FileService(
            storageService = storageService,
            fileRepository = fileRepository,
            userDetailServiceClient = userDetailServiceClient,
            fileShareRepository = fileShareRepository,
            outboxRepository = outboxRepository,
            objectMapper = objectMapper,
            aiProcessingServiceClient = aiProcessingServiceClient,
            tracer = tracer
        )

        val jwt = Jwt.withTokenValue("test-token")
            .header("alg", "none")
            .claim("sub", currentUserId)
            .claim("realm_access", mapOf("roles" to listOf("admin", "manager", "staff")))
            .build()
        val authorities = listOf(
            SimpleGrantedAuthority("ROLE_ADMIN"),
            SimpleGrantedAuthority("ROLE_MANAGER"),
            SimpleGrantedAuthority("ROLE_STAFF")
        )
        SecurityContextHolder.getContext().authentication = JwtAuthenticationToken(jwt, authorities)
    }

    @AfterEach
    fun tearDown() {
        clearAllMocks()
        TestSecurityContext.clear()
    }

    @Test
    fun `prepareDownload throws FileNotFoundException when file does not exist`() {
        val fileId = UUID.randomUUID()
        every { fileRepository.findById(fileId) } returns Optional.empty()

        TestSecurityContext.setUser(currentUserId, roles = listOf("admin"))

        assertThrows<FileNotFoundException> {
            fileService.prepareDownload(fileId.toString())
        }
    }

    @Test
    fun `prepareDownload throws StorageNotFoundException when objectKey is blank`() {
        val fileId = UUID.randomUUID()
        val version = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = "",
            filename = "doc.txt",
            contentType = "text/plain",
            size = 123L,
            checksum = "abc"
        )
        val file = File(
            id = fileId,
            ownerId = currentUserId,
            department = currentDept,
            currentVersion = version,
            latestFilename = "doc.txt",
            latestContentType = "text/plain",
            latestSize = 123L
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        TestSecurityContext.setUser(currentUserId, roles = listOf("admin"))

        assertThrows<StorageNotFoundException> {
            fileService.prepareDownload(fileId.toString())
        }
    }

    @Test
    fun `prepareDownload falls back to octet-stream when MediaType parsing fails`() {
        val fileId = UUID.randomUUID()
        val version = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = testObjectKey,
            filename = "doc.txt",
            contentType = "not-a-media-type",
            size = 123L,
            checksum = "abc"
        )
        val file = File(
            id = fileId,
            ownerId = currentUserId,
            department = currentDept,
            currentVersion = version,
            latestFilename = "doc.txt",
            latestContentType = "not-a-media-type",
            latestSize = 123L
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { storageService.statObjectSize(testObjectKey) } returns 123L
        every { storageService.getObject(testObjectKey) } returns ByteArrayInputStream("hi".toByteArray())

        TestSecurityContext.setUser(currentUserId, roles = listOf("admin"))

        val payload = fileService.prepareDownload(fileId.toString())

        assertNotNull(payload)
        assertEquals(123L, payload.contentLength)
        assertEquals("doc.txt", payload.filename)
        assertEquals(MediaType.APPLICATION_OCTET_STREAM, payload.contentType)
    }

    @Test
    fun `prepareDownload throws AccessDenied when user cannot access and share lookup returns null`() {
        val fileId = UUID.randomUUID()
        val version = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = testObjectKey,
            filename = "doc.txt",
            contentType = "text/plain",
            size = 123L,
            checksum = "abc"
        )
        val file = File(
            id = fileId,
            ownerId = otherUserId,
            department = "Other",
            currentVersion = version,
            latestFilename = "doc.txt",
            latestContentType = "text/plain",
            latestSize = 123L
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { userDetailServiceClient.getUserById(UUID.fromString(currentUserId)) } returns
            com.tusuploaderservice.dtos.UserDTO(
                id = UUID.fromString(currentUserId),
                email = "t@test.com",
                department = currentDept,
                organization = "Test Org",
                fullName = "Test",
                deleted = false,
                role = Role.STAFF
            )
        every { fileShareRepository.findByFileIdAndSharedWith(fileId, currentUserId) } returns null

        TestSecurityContext.setUser(currentUserId, roles = listOf("staff"))

        assertThrows<AccessDeniedException> {
            fileService.prepareDownload(fileId.toString())
        }
    }

    @Test
    fun `validateAiAnalysis trims blank feedback and returns accepted with null feedback`() {
        val fileId = UUID.randomUUID()
        val fileVersion = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = testObjectKey,
            filename = "doc.txt",
            contentType = "text/plain",
            size = 1L,
            checksum = "c",
            aiProcessingStatus = AiProcessingStatus.FAILED
        )
        val file = File(
            id = fileId,
            ownerId = currentUserId,
            department = currentDept,
            currentVersion = fileVersion,
            latestFilename = "doc.txt",
            latestContentType = "text/plain",
            latestSize = 1L
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { fileRepository.save(any()) } answers { firstArg() }
        // outboxRepository.save returns FilesOutboxEvents (non-null)
        every { outboxRepository.save(any()) } answers { firstArg() }

        TestSecurityContext.setUser(currentUserId, roles = listOf("admin"))

        val dto = fileService.validateAiAnalysis(
            fileId.toString(),
            AiAnalysisValidateRequestDTO(
                accepted = true,
                feedback = "   "
            )
        )

        assertEquals(true, dto.validationAccepted)
        assertNull(dto.validationFeedback)
    }

    @Test
    fun `retryAiProcessing throws InvalidAiAnalysisStateException when status is not FAILED`() {
        val fileId = UUID.randomUUID()
        val fileVersion = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = testObjectKey,
            filename = "doc.txt",
            contentType = "text/plain",
            size = 1L,
            checksum = "c",
            aiProcessingStatus = AiProcessingStatus.PENDING
        )
        val file = File(
            id = fileId,
            ownerId = currentUserId,
            department = currentDept,
            currentVersion = fileVersion,
            latestFilename = "doc.txt",
            latestContentType = "text/plain",
            latestSize = 1L
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)

        TestSecurityContext.setUser(currentUserId, roles = listOf("admin"))

        assertThrows<com.tusuploaderservice.exceptions.InvalidAiAnalysisStateException> {
            fileService.retryAiProcessing(fileId.toString())
        }
    }

    @Test
    fun `queryDocuments throws AccessDeniedException when requested fileId is not visible`() {
        val request = FileQueryRequest(
            question = "q",
            topK = 3,
            fileId = UUID.randomUUID().toString()
        )

        every { fileRepository.findAll() } returns emptyList()

        TestSecurityContext.setUser(currentUserId, roles = listOf("staff"))

        assertThrows<AccessDeniedException> {
            fileService.queryDocuments(request)
        }
    }

    @Test
    fun `queryDocuments maps visible files and source previews for admin`() {
        val fileId = UUID.randomUUID()
        val versionId = UUID.randomUUID()
        val version = FileVersion(
            id = versionId,
            versionNumber = 1,
            objectKey = testObjectKey,
            filename = "fallback.txt",
            contentType = "text/plain",
            size = 10L,
            checksum = "c"
        )
        val file = File(
            id = fileId,
            ownerId = otherUserId,
            department = currentDept,
            currentVersion = version,
            latestFilename = "visible.txt",
            latestContentType = "text/plain",
            latestSize = 10L
        )
        val capturedRequest = slot<AiRagQueryRequest>()
        val longContent = "x".repeat(250)

        every { fileRepository.findAll() } returns listOf(file)
        every { userDetailServiceClient.getUserById(UUID.fromString(currentUserId)) } returns UserDTO(
            id = UUID.fromString(currentUserId),
            email = "admin@test.com",
            department = currentDept,
            organization = "Test Org",
            fullName = "Admin User",
            role = Role.ADMIN,
            deleted = false
        )
        every { aiProcessingServiceClient.queryDocuments(capture(capturedRequest)) } returns AiRagQueryResponse(
            answer = "answer",
            sources = listOf(
                AiDocumentSource(
                    fileVersionId = versionId.toString(),
                    chunkIndex = 2,
                    content = longContent,
                    similarity = 0.9
                )
            ),
            totalChunksFound = 1
        )

        TestSecurityContext.setUser(currentUserId, roles = listOf("admin"))

        val result = fileService.queryDocuments(FileQueryRequest(question = "What is inside?", topK = 7))

        assertEquals("answer", result.answer)
        assertEquals(1, result.sources.size)
        assertEquals("visible.txt", result.sources[0].fileName)
        assertEquals(220, result.sources[0].preview.length)
        assertEquals(listOf(versionId.toString()), capturedRequest.captured.filterByFileVersionIds)
        assertEquals("Admin User", capturedRequest.captured.userName)
        assertEquals(currentDept, capturedRequest.captured.userDepartment)
        assertEquals(7, capturedRequest.captured.topK)
    }

    @Test
    fun `queryDocuments throws PersistenceException when AI service returns null`() {
        val fileId = UUID.randomUUID()
        val version = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = testObjectKey,
            filename = "doc.txt",
            contentType = "text/plain",
            size = 10L,
            checksum = "c"
        )
        val file = File(
            id = fileId,
            ownerId = currentUserId,
            currentVersion = version,
            latestFilename = "doc.txt"
        )

        every { fileRepository.findAll() } returns listOf(file)
        every { userDetailServiceClient.getUserById(UUID.fromString(currentUserId)) } returns null
        every { aiProcessingServiceClient.queryDocuments(any()) } returns null

        TestSecurityContext.setUser(currentUserId, roles = listOf("staff"))

        assertThrows<PersistenceException> {
            fileService.queryDocuments(FileQueryRequest(question = "q"))
        }
    }

    @Test
    fun `getAiMetadata falls back to latest version and allows read share`() {
        val fileId = UUID.randomUUID()
        val sharedUserId = UUID.randomUUID().toString()
        val oldVersion = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = "old",
            filename = "old.txt",
            contentType = "text/plain",
            size = 1L,
            checksum = "old",
            aiProcessingStatus = AiProcessingStatus.PENDING
        )
        val latestVersion = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 2,
            objectKey = testObjectKey,
            filename = "new.txt",
            contentType = "text/plain",
            size = 2L,
            checksum = "new",
            aiProcessingStatus = AiProcessingStatus.COMPLETED,
            aiSummary = "summary",
            aiTags = " finance, , urgent ",
            aiSensitivity = SensitivityLevel.CONFIDENTIAL
        )
        val file = File(
            id = fileId,
            ownerId = otherUserId,
            currentVersion = null,
            latestFilename = "new.txt",
            versions = mutableListOf(oldVersion, latestVersion)
        )
        val share = FileShare(file = file, sharedWith = sharedUserId, permission = Permission.READ)

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { userDetailServiceClient.getUserById(UUID.fromString(sharedUserId)) } returns null
        every { fileShareRepository.findByFileIdAndSharedWith(fileId, sharedUserId) } returns share

        TestSecurityContext.setUser(sharedUserId, roles = listOf("staff"))

        val result = fileService.getAiMetadata(fileId.toString())

        assertEquals(AiProcessingStatus.COMPLETED, result.status)
        assertEquals("summary", result.summary)
        assertEquals(listOf("finance", "urgent"), result.tags)
        assertEquals(SensitivityLevel.CONFIDENTIAL, result.sensitivity)
    }

    @Test
    fun `reprocessAiAnalysis resets metadata and publishes outbox event`() {
        val fileId = UUID.randomUUID()
        val ownerId = UUID.randomUUID().toString()
        val fileVersion = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = testObjectKey,
            filename = "doc.txt",
            contentType = "text/plain",
            size = 1L,
            checksum = "c",
            aiProcessingStatus = AiProcessingStatus.COMPLETED,
            aiSummary = "old",
            aiTags = "old",
            aiSensitivity = SensitivityLevel.INTERNAL,
            aiErrorMessage = "old error",
            aiValidationAccepted = true,
            aiValidationFeedback = "ok",
            aiValidatedBy = ownerId
        )
        val file = File(
            id = fileId,
            ownerId = ownerId,
            department = currentDept,
            currentVersion = fileVersion,
            latestFilename = "doc.txt"
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { fileRepository.save(any()) } answers { firstArg() }
        every { outboxRepository.save(any()) } answers { firstArg() }
        every { userDetailServiceClient.getUserById(any()) } returns null

        TestSecurityContext.setUser(ownerId, roles = listOf("staff"))

        val result = fileService.reprocessAiAnalysis(
            fileId.toString(),
            AiAnalysisReprocessRequestDTO(feedback = "try again")
        )

        assertEquals(AiProcessingStatus.PENDING, result.status)
        assertNull(result.summary)
        assertNull(result.tags)
        assertNull(result.sensitivity)
        assertNull(result.errorMessage)
        assertNull(result.validationAccepted)
        verify(exactly = 1) { fileRepository.save(file) }
        verify(exactly = 1) { outboxRepository.save(match { it.type == "FILE_REPROCESS_REQUESTED" }) }
    }

    @Test
    fun `reprocessAiAnalysis denies read-only share`() {
        val fileId = UUID.randomUUID()
        val sharedUserId = UUID.randomUUID().toString()
        val fileVersion = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = testObjectKey,
            filename = "doc.txt",
            contentType = "text/plain",
            size = 1L,
            checksum = "c"
        )
        val file = File(
            id = fileId,
            ownerId = otherUserId,
            department = "Other",
            currentVersion = fileVersion,
            latestFilename = "doc.txt"
        )
        val share = FileShare(file = file, sharedWith = sharedUserId, permission = Permission.READ)

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { userDetailServiceClient.getUserById(UUID.fromString(sharedUserId)) } returns null
        every { fileShareRepository.findByFileIdAndSharedWith(fileId, sharedUserId) } returns share

        TestSecurityContext.setUser(sharedUserId, roles = listOf("staff"))

        assertThrows<AccessDeniedException> {
            fileService.reprocessAiAnalysis(fileId.toString(), AiAnalysisReprocessRequestDTO())
        }
        verify(exactly = 0) { fileRepository.save(any()) }
        verify(exactly = 0) { outboxRepository.save(any()) }
    }

    @Test
    fun `prepareDownload denies access when share lookup fails`() {
        val fileId = UUID.randomUUID()
        val version = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = testObjectKey,
            filename = "doc.txt",
            contentType = "text/plain",
            size = 123L,
            checksum = "abc"
        )
        val file = File(
            id = fileId,
            ownerId = otherUserId,
            department = "Other",
            currentVersion = version,
            latestFilename = "doc.txt",
            latestContentType = "text/plain",
            latestSize = 123L
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { userDetailServiceClient.getUserById(UUID.fromString(currentUserId)) } returns null
        every { fileShareRepository.findByFileIdAndSharedWith(fileId, currentUserId) } throws RuntimeException("share db down")

        TestSecurityContext.setUser(currentUserId, roles = listOf("staff"))

        assertThrows<AccessDeniedException> {
            fileService.prepareDownload(fileId.toString())
        }
        verify(exactly = 0) { storageService.getObject(any()) }
    }

    @Test
    fun `getDepartmentFiles returns empty response when department cannot be resolved`() {
        every { userDetailServiceClient.getUserById(UUID.fromString(currentUserId)) } returns null

        TestSecurityContext.setUser(currentUserId, roles = listOf("staff"))

        val result = fileService.getDepartmentFiles(FileQuery(pageSize = 25))

        assertTrue(result.items.isEmpty())
        assertEquals(0, result.page)
        assertEquals(25, result.pageSize)
        assertEquals(0L, result.totalElements)
        assertEquals(0, result.totalPages)
        verify(exactly = 0) { fileRepository.findAll() }
    }

    @Test
    fun `getAiMetadata allows owner without checking department or shares`() {
        val fileId = UUID.randomUUID()
        val version = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = testObjectKey,
            filename = "own.txt",
            contentType = "text/plain",
            size = 1L,
            checksum = "c",
            aiProcessingStatus = AiProcessingStatus.COMPLETED,
            aiSummary = "owner summary"
        )
        val file = File(
            id = fileId,
            ownerId = currentUserId,
            currentVersion = version,
            latestFilename = "own.txt"
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)

        TestSecurityContext.setUser(currentUserId, roles = listOf("staff"))

        val result = fileService.getAiMetadata(fileId.toString())

        assertEquals("owner summary", result.summary)
        verify(exactly = 0) { fileShareRepository.findByFileIdAndSharedWith(any(), any()) }
    }

    @Test
    fun `getAiMetadata denies unrelated user when department and share do not match`() {
        val fileId = UUID.randomUUID()
        val version = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = testObjectKey,
            filename = "private.txt",
            contentType = "text/plain",
            size = 1L,
            checksum = "c"
        )
        val file = File(
            id = fileId,
            ownerId = otherUserId,
            department = "Finance",
            currentVersion = version,
            latestFilename = "private.txt"
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { userDetailServiceClient.getUserById(UUID.fromString(currentUserId)) } returns UserDTO(
            id = UUID.fromString(currentUserId),
            email = "staff@test.com",
            department = currentDept,
            organization = "Test Org",
            fullName = "Staff",
            role = Role.STAFF,
            deleted = false
        )
        every { fileShareRepository.findByFileIdAndSharedWith(fileId, currentUserId) } returns null

        TestSecurityContext.setUser(currentUserId, roles = listOf("staff"))

        assertThrows<AccessDeniedException> {
            fileService.getAiMetadata(fileId.toString())
        }
    }

    @Test
    fun `retryAiProcessing allows manager in same department`() {
        val fileId = UUID.randomUUID()
        val managerId = UUID.randomUUID().toString()
        val version = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = testObjectKey,
            filename = "failed.txt",
            contentType = "text/plain",
            size = 1L,
            checksum = "c",
            aiProcessingStatus = AiProcessingStatus.FAILED,
            aiSummary = "old"
        )
        val file = File(
            id = fileId,
            ownerId = otherUserId,
            department = currentDept,
            organization = "Test Org",
            currentVersion = version,
            latestFilename = "failed.txt"
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { userDetailServiceClient.getUserById(UUID.fromString(managerId)) } returns UserDTO(
            id = UUID.fromString(managerId),
            email = "manager@test.com",
            department = currentDept,
            organization = "Test Org",
            fullName = "Manager",
            role = Role.MANAGER,
            deleted = false
        )
        every { userDetailServiceClient.getUserById(UUID.fromString(otherUserId)) } returns null
        every { fileRepository.save(any()) } answers { firstArg() }
        every { outboxRepository.save(any()) } answers { firstArg() }

        TestSecurityContext.setUser(managerId, roles = listOf("manager"))

        val result = fileService.retryAiProcessing(fileId.toString())

        assertEquals(AiProcessingStatus.PENDING, result.status)
        verify { outboxRepository.save(match { it.type == "FILE_REPROCESS_REQUESTED" }) }
    }

    @Test
    fun `validateAiAnalysis denies manager from a different department`() {
        val fileId = UUID.randomUUID()
        val managerId = UUID.randomUUID().toString()
        val version = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = testObjectKey,
            filename = "other-dept.txt",
            contentType = "text/plain",
            size = 1L,
            checksum = "c"
        )
        val file = File(
            id = fileId,
            ownerId = otherUserId,
            department = "Finance",
            currentVersion = version,
            latestFilename = "other-dept.txt"
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { userDetailServiceClient.getUserById(UUID.fromString(managerId)) } returns UserDTO(
            id = UUID.fromString(managerId),
            email = "manager@test.com",
            department = currentDept,
            organization = "Test Org",
            fullName = "Manager",
            role = Role.MANAGER,
            deleted = false
        )
        every { fileShareRepository.findByFileIdAndSharedWith(fileId, managerId) } returns null

        TestSecurityContext.setUser(managerId, roles = listOf("manager"))

        assertThrows<AccessDeniedException> {
            fileService.validateAiAnalysis(fileId.toString(), AiAnalysisValidateRequestDTO(accepted = false))
        }
        verify(exactly = 0) { fileRepository.save(any()) }
    }

    @Test
    fun `softDelete allows manager in same department`() {
        val fileId = UUID.randomUUID()
        val managerId = UUID.randomUUID().toString()
        val file = File(
            id = fileId,
            ownerId = otherUserId,
            department = currentDept,
            organization = "Test Org",
            latestFilename = "dept.txt"
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { userDetailServiceClient.getUserById(UUID.fromString(managerId)) } returns UserDTO(
            id = UUID.fromString(managerId),
            email = "manager@test.com",
            department = currentDept,
            organization = "Test Org",
            fullName = "Manager",
            role = Role.MANAGER,
            deleted = false
        )
        every { fileRepository.save(any()) } answers { firstArg() }

        TestSecurityContext.setUser(managerId, roles = listOf("manager"))

        fileService.softDelete(fileId.toString())

        assertTrue(file.deleted)
        verify { fileRepository.save(match { it.deleted }) }
    }

    @Test
    fun `softDelete denies manager from different department`() {
        val fileId = UUID.randomUUID()
        val managerId = UUID.randomUUID().toString()
        val file = File(
            id = fileId,
            ownerId = otherUserId,
            department = "Finance",
            latestFilename = "finance.txt"
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { userDetailServiceClient.getUserById(UUID.fromString(managerId)) } returns UserDTO(
            id = UUID.fromString(managerId),
            email = "manager@test.com",
            department = currentDept,
            organization = "Test Org",
            fullName = "Manager",
            role = Role.MANAGER,
            deleted = false
        )

        TestSecurityContext.setUser(managerId, roles = listOf("manager"))

        assertThrows<AccessDeniedException> {
            fileService.softDelete(fileId.toString())
        }
        verify(exactly = 0) { fileRepository.save(any()) }
    }

    @Test
    fun `softDelete denies non owner staff`() {
        val fileId = UUID.randomUUID()
        val file = File(
            id = fileId,
            ownerId = otherUserId,
            department = currentDept,
            latestFilename = "owned-by-other.txt"
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { userDetailServiceClient.getUserById(UUID.fromString(currentUserId)) } returns UserDTO(
            id = UUID.fromString(currentUserId),
            email = "staff@test.com",
            department = currentDept,
            organization = "Test Org",
            fullName = "Staff",
            role = Role.STAFF,
            deleted = false
        )

        TestSecurityContext.setUser(currentUserId, roles = listOf("staff"))

        assertThrows<AccessDeniedException> {
            fileService.softDelete(fileId.toString())
        }
        verify(exactly = 0) { fileRepository.save(any()) }
    }
}
