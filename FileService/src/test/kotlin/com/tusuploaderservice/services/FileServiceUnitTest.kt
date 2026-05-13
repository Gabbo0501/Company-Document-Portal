package com.tusuploaderservice.services

import com.fasterxml.jackson.databind.ObjectMapper
import com.tusuploaderservice.dtos.AiAnalysisValidateRequestDTO
import com.tusuploaderservice.dtos.FileQuery
import com.tusuploaderservice.dtos.MetadataUpdate
import com.tusuploaderservice.dtos.UserDTO
import com.tusuploaderservice.exceptions.FileNotFoundException
import com.tusuploaderservice.exceptions.InvalidFileNameException
import com.tusuploaderservice.exceptions.StorageNotFoundException
import com.tusuploaderservice.models.File
import com.tusuploaderservice.models.FileShare
import com.tusuploaderservice.models.FileVersion
import com.tusuploaderservice.models.Permission
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.repositories.FileShareRepository
import com.tusuploaderservice.repositories.FilesOutboxEventsRepository
import io.mockk.*
import io.micrometer.tracing.Tracer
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
import java.io.ByteArrayInputStream
import java.util.*
import com.tusuploaderservice.security.TestSecurityContext

class FileServiceUnitTest {

    private lateinit var uploadService: UploadService
    private lateinit var storageService: StorageService
    private lateinit var fileRepository: FileRepository
    private lateinit var userDetailServiceClient: UserDetailServiceClient
    private lateinit var fileShareRepository: FileShareRepository
    private lateinit var kafkaTemplate: KafkaTemplate<String, Any>
    private lateinit var fileService: FileService
    private lateinit var objectMapper: ObjectMapper
    private lateinit var outboxRepository: FilesOutboxEventsRepository
    private lateinit var aiProcessingServiceClient: AIProcessingServiceClient
    private lateinit var tracer: Tracer

    private val testFileId = UUID.randomUUID()
    private val testOwnerId = "7a81627d-9d6d-4dfc-bcd7-32255e64be50"
    private val testObjectKey = "files/test-file"

    @BeforeEach
    fun setup() {
        uploadService = mockk()
        storageService = mockk()
        fileRepository = mockk()
        userDetailServiceClient = mockk()
        fileShareRepository = mockk()
        kafkaTemplate = mockk(relaxed = true)
        outboxRepository = mockk()
        objectMapper = ObjectMapper()
        aiProcessingServiceClient = mockk()
        tracer = mockk(relaxed = true)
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

        every { userDetailServiceClient.getUserById(any()) } returns UserDTO(
            id = UUID.fromString(testOwnerId),
            email = "owner@test.com",
            department = "Engineering",
            organization = "Test Org",
            fullName = "Owner User",
            role = com.tusuploaderservice.dtos.Role.STAFF,
            deleted = false
        )

        // Setup security context with mock JWT
        val jwt = Jwt.withTokenValue("test-token")
            .header("alg", "none")
            .claim("sub", testOwnerId)
            .claim("realm_access", mapOf("roles" to listOf("admin", "manager", "staff")))
            .build()
        val authorities = listOf(
            SimpleGrantedAuthority("ROLE_ADMIN"),
            SimpleGrantedAuthority("ROLE_MANAGER"),
            SimpleGrantedAuthority("ROLE_STAFF"),
        )
        val authentication = JwtAuthenticationToken(jwt, authorities)
        SecurityContextHolder.getContext().authentication = authentication
    }

    @AfterEach
    fun tearDown() {
        clearAllMocks()
        TestSecurityContext.clear()
    }

    @Test
    fun `getFileById should return file DTO when file exists`() {
        // Given
        val fileVersion = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = testObjectKey,
            filename = "test.txt",
            contentType = "text/plain",
            size = 1000L,
            checksum = "abc123"
        )
        val file = File(
            id = testFileId,
            ownerId = testOwnerId,
            currentVersion = fileVersion,
            latestFilename = "test.txt",
            latestContentType = "text/plain",
            latestSize = 1000L,
            latestChecksum = "abc123"
        )
        every { fileRepository.findById(testFileId) } returns Optional.of(file)

        // When
        val result = fileService.getFileById(testFileId.toString())

        // Then
        assertNotNull(result)
        assertEquals(testFileId, result.id)
        assertEquals("test.txt", result.latestFileName)
        verify(exactly = 1) { fileRepository.findById(testFileId) }
    }

    @Test
    fun `patchMetadata should update filename when valid`() {
        val newFilename = "updated-file.txt"
        val update = MetadataUpdate(filename = newFilename)
        val file = File(
            id = testFileId,
            ownerId = testOwnerId,
            latestFilename = "old-file.txt",
            latestContentType = "text/plain",
            latestSize = 1000L,
            department = "Engineering"
        )
        val updatedFile = File(
            id = testFileId,
            ownerId = testOwnerId,
            latestFilename = newFilename,
            latestContentType = "text/plain",
            latestSize = 1000L,
            department = "Engineering"
        )

        every { fileRepository.findById(testFileId) } returns Optional.of(file)
        every { fileRepository.save(any()) } returns updatedFile

        val result = fileService.patchMetadata(testFileId.toString(), update)

        assertNotNull(result)
        assertEquals(newFilename, result.latestFileName)
        verify(exactly = 1) { fileRepository.findById(testFileId) }
        verify(exactly = 1) { fileRepository.save(match { it.latestFilename == newFilename }) }
    }

    @Test
    fun `patchMetadata should throw exception when filename is blank`() {
        val update = MetadataUpdate(filename = "  ")
        val file = File(
            id = testFileId,
            ownerId = testOwnerId,
            latestFilename = "test.txt"
        )
        every { fileRepository.findById(testFileId) } returns Optional.of(file)

        assertThrows<InvalidFileNameException> {
            fileService.patchMetadata(testFileId.toString(), update)
        }
        verify(exactly = 1) { fileRepository.findById(testFileId) }
        verify(exactly = 0) { fileRepository.save(any()) }
    }

    @Test
    fun `patchMetadata should throw exception when file does not exist`() {
        val update = MetadataUpdate(filename = "new-file.txt")
        every { fileRepository.findById(testFileId) } returns Optional.empty()

        assertThrows<FileNotFoundException> {
            fileService.patchMetadata(testFileId.toString(), update)
        }
        verify(exactly = 1) { fileRepository.findById(testFileId) }
        verify(exactly = 0) { fileRepository.save(any()) }
    }

    @Test
    fun `prepareDownload should return download payload when file exists`() {
        val fileVersion = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = testObjectKey,
            filename = "test.txt",
            contentType = "text/plain",
            size = 1000L,
            checksum = "abc123"
        )
        val file = File(
            id = testFileId,
            ownerId = testOwnerId,
            currentVersion = fileVersion,
            latestFilename = "test.txt",
            latestContentType = "text/plain",
            latestSize = 1000L
        )
        val inputStream = ByteArrayInputStream("test content".toByteArray())

        every { fileRepository.findById(testFileId) } returns Optional.of(file)
        every { storageService.statObjectSize(testObjectKey) } returns 1000L
        every { storageService.getObject(testObjectKey) } returns inputStream

        val result = fileService.prepareDownload(testFileId.toString())

        assertNotNull(result)
        assertEquals("test.txt", result.filename)
        assertEquals(1000L, result.contentLength)
        verify(exactly = 1) { fileRepository.findById(testFileId) }
        verify(exactly = 1) { storageService.statObjectSize(testObjectKey) }
        verify(exactly = 1) { storageService.getObject(testObjectKey) }
    }

    @Test
    fun `prepareDownload should throw exception when object key is missing`() {
        val fileVersion = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = "",
            filename = "test.txt",
            contentType = "text/plain",
            size = 1000L
        )
        val file = File(
            id = testFileId,
            ownerId = testOwnerId,
            currentVersion = fileVersion,
            latestFilename = "test.txt"
        )
        every { fileRepository.findById(testFileId) } returns Optional.of(file)

        assertThrows<StorageNotFoundException> {
            fileService.prepareDownload(testFileId.toString())
        }
        verify(exactly = 1) { fileRepository.findById(testFileId) }
        verify(exactly = 0) { storageService.getObject(any()) }
    }

    @Test
    fun `softDelete should mark file as deleted`() {
        val file = File(
            id = testFileId,
            ownerId = testOwnerId,
            latestFilename = "test.txt",
            latestContentType = "text/plain",
            latestSize = 1000L,
            department = "Engineering"
        )
        every { fileRepository.findById(testFileId) } returns Optional.of(file)
        every { fileRepository.save(any()) } answers { firstArg() }

        fileService.softDelete(testFileId.toString())

        verify(exactly = 2) { fileRepository.findById(testFileId) }
        verify(exactly = 1) { fileRepository.save(match { it.deleted }) }
    }

    @Test
    fun `getFileById should throw PersistenceException on unexpected error`() {
        every { fileRepository.findById(testFileId) } throws RuntimeException("boom")

        TestSecurityContext.setUser(
            userId = testOwnerId,
            roles = listOf("admin")
        )

        assertThrows<com.tusuploaderservice.exceptions.PersistenceException> {
            fileService.getFileById(testFileId.toString())
        }
    }
}

class FileServiceAuthorizationUnitTest {

    private lateinit var uploadService: UploadService
    private lateinit var storageService: StorageService
    private lateinit var fileRepository: FileRepository
    private lateinit var userDetailServiceClient: UserDetailServiceClient
    private lateinit var fileShareRepository: FileShareRepository
    private lateinit var kafkaTemplate: KafkaTemplate<String, Any>
    private lateinit var fileService: FileService
    private lateinit var objectMapper: ObjectMapper
    private lateinit var outboxRepository: FilesOutboxEventsRepository
    private lateinit var aiProcessingServiceClient: AIProcessingServiceClient
    private lateinit var tracer: Tracer

    private val fileId: UUID = UUID.randomUUID()

    @BeforeEach
    fun setup() {
        uploadService = mockk()
        storageService = mockk()
        fileRepository = mockk()
        userDetailServiceClient = mockk()
        fileShareRepository = mockk()
        kafkaTemplate = mockk(relaxed = true)
        outboxRepository = mockk()
        objectMapper = ObjectMapper()
        aiProcessingServiceClient = mockk()
        tracer = mockk(relaxed = true)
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

        every { userDetailServiceClient.getUserById(any()) } returns UserDTO(
            id = UUID.randomUUID(),
            email = "user@test.com",
            department = "Engineering",
            organization = "Test Org",
            fullName = "Test User",
            role = com.tusuploaderservice.dtos.Role.STAFF,
            deleted = false
        )
    }

    @AfterEach
    fun tearDown() {
        clearAllMocks()
        TestSecurityContext.clear()
    }

    @Test
    fun `non owner non admin cannot patch metadata`() {
        val file = File(
            id = fileId,
            ownerId = "user-owner",
            latestFilename = "old.txt"
        )
        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { fileShareRepository.findByFileIdAndSharedWith(fileId, "user-other") } returns null

        TestSecurityContext.setUser(
            userId = "user-other",
            roles = listOf("STAFF")
        )

        assertThrows<com.tusuploaderservice.exceptions.AccessDeniedException> {
            fileService.patchMetadata(fileId.toString(), MetadataUpdate(filename = "new.txt"))
        }
    }

    @Test
    fun `owner can patch metadata even if staff`() {
        val file = File(
            id = fileId,
            ownerId = "user-owner",
            latestFilename = "old.txt"
        )
        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { fileRepository.save(any()) } answers { firstArg() }

        TestSecurityContext.setUser(
            userId = "user-owner",
            roles = listOf("STAFF")
        )

        val result = fileService.patchMetadata(fileId.toString(), MetadataUpdate(filename = "new.txt"))
        assertEquals("new.txt", result.latestFileName)
    }

    @Test
    fun `admin can patch metadata for any file`() {
        val file = File(
            id = fileId,
            ownerId = "user-owner",
            latestFilename = "old.txt"
        )
        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { fileRepository.save(any()) } answers { firstArg() }

        TestSecurityContext.setUser(
            userId = "admin-user",
            roles = listOf("ADMIN")
        )

        val result = fileService.patchMetadata(fileId.toString(), MetadataUpdate(filename = "admin-new.txt"))
        assertEquals("admin-new.txt", result.latestFileName)
    }

    @Test
    fun `staff in same department can read department file`() {
        val staffId = UUID.randomUUID().toString()
        val file = File(
            id = fileId,
            ownerId = UUID.randomUUID().toString(),
            department = "Engineering",
            latestFilename = "dept-doc.txt"
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { userDetailServiceClient.getUserById(UUID.fromString(staffId)) } returns UserDTO(
            id = UUID.fromString(staffId),
            email = "staff@test.com",
            department = "Engineering",
            organization = "Test Org",
            fullName = "Staff User",
            role = com.tusuploaderservice.dtos.Role.STAFF,
            deleted = false
        )

        TestSecurityContext.setUser(
            userId = staffId,
            roles = listOf("STAFF")
        )

        val result = fileService.getFileById(fileId.toString())

        assertEquals("dept-doc.txt", result.latestFileName)
    }

    @Test
    fun `staff in same department cannot patch department file metadata`() {
        val staffId = UUID.randomUUID().toString()
        val file = File(
            id = fileId,
            ownerId = UUID.randomUUID().toString(),
            department = "Engineering",
            latestFilename = "old.txt"
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { fileShareRepository.findByFileIdAndSharedWith(fileId, staffId) } returns null

        TestSecurityContext.setUser(
            userId = staffId,
            roles = listOf("STAFF")
        )

        assertThrows<com.tusuploaderservice.exceptions.AccessDeniedException> {
            fileService.patchMetadata(fileId.toString(), MetadataUpdate(filename = "new.txt"))
        }
    }

    @Test
    fun `manager in same department can patch department file metadata`() {
        val managerId = UUID.randomUUID().toString()
        val file = File(
            id = fileId,
            ownerId = UUID.randomUUID().toString(),
            department = "Engineering",
            latestFilename = "old.txt"
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { userDetailServiceClient.getUserById(UUID.fromString(managerId)) } returns UserDTO(
            id = UUID.fromString(managerId),
            email = "manager@test.com",
            department = "Engineering",
            organization = "Test Org",
            fullName = "Manager User",
            role = com.tusuploaderservice.dtos.Role.MANAGER,
            deleted = false
        )
        every { fileRepository.save(any()) } answers { firstArg() }

        TestSecurityContext.setUser(
            userId = managerId,
            roles = listOf("MANAGER")
        )

        val result = fileService.patchMetadata(fileId.toString(), MetadataUpdate(filename = "manager-new.txt"))

        assertEquals("manager-new.txt", result.latestFileName)
    }

    @Test
    fun `write share recipient can validate AI analysis`() {
        val ownerId = UUID.randomUUID().toString()
        val sharedUserId = UUID.randomUUID().toString()
        val version = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = "object-key",
            filename = "doc.txt",
            contentType = "text/plain",
            size = 100L,
            checksum = "checksum"
        )
        val file = File(
            id = fileId,
            ownerId = ownerId,
            currentVersion = version,
            latestFilename = "doc.txt"
        )
        version.file = file
        val share = FileShare(
            id = UUID.randomUUID(),
            file = file,
            sharedWith = sharedUserId,
            permission = Permission.WRITE
        )

        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { fileShareRepository.findByFileIdAndSharedWith(fileId, sharedUserId) } returns share
        every { fileRepository.save(file) } returns file
        every { outboxRepository.save(any()) } answers { firstArg() }
        every { userDetailServiceClient.getUserById(any()) } returns null

        TestSecurityContext.setUser(
            userId = sharedUserId,
            roles = listOf("STAFF")
        )

        val result = fileService.validateAiAnalysis(
            fileId.toString(),
            AiAnalysisValidateRequestDTO(accepted = true, feedback = "ok")
        )

        assertEquals(true, result.validationAccepted)
        assertEquals(sharedUserId, result.validatedBy)
        verify(exactly = 1) { outboxRepository.save(any()) }
    }
}
