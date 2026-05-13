package com.tusuploaderservice.services

import com.tusuploaderservice.dtos.FileQuery
import com.tusuploaderservice.dtos.Role
import com.tusuploaderservice.dtos.SortDirection
import com.tusuploaderservice.dtos.SortField
import com.tusuploaderservice.dtos.SortSpec
import com.tusuploaderservice.models.File
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.repositories.FileShareRepository
import com.tusuploaderservice.repositories.FilesOutboxEventsRepository
import io.mockk.*
import io.micrometer.tracing.Tracer
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import java.util.*
import java.time.Instant
import com.tusuploaderservice.security.TestSecurityContext
import com.tusuploaderservice.services.UserDetailServiceClient

class FileServiceFilteringUnitTest {

    private lateinit var storageService: StorageService
    private lateinit var fileRepository: FileRepository
    private lateinit var userDetailServiceClient: UserDetailServiceClient
    private lateinit var fileShareRepository: FileShareRepository
    private lateinit var outboxRepository: FilesOutboxEventsRepository
    private lateinit var objectMapper: com.fasterxml.jackson.databind.ObjectMapper
    private lateinit var aiProcessingServiceClient: AIProcessingServiceClient
    private lateinit var tracer: Tracer
    private lateinit var kafkaTemplate: KafkaTemplate<String, Any>

    private lateinit var fileService: FileService

    private val testOwnerId = "7a81627d-9d6d-4dfc-bcd7-32255e64be50"
    private val testObjectKey = "files/test-file"

    @BeforeEach
    fun setup() {
        storageService = mockk()
        fileRepository = mockk()
        userDetailServiceClient = mockk()
        fileShareRepository = mockk()
        outboxRepository = mockk()
        objectMapper = com.fasterxml.jackson.databind.ObjectMapper()
        aiProcessingServiceClient = mockk()
        tracer = mockk(relaxed = true)
        kafkaTemplate = mockk(relaxed = true)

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

        every { userDetailServiceClient.getUserById(any()) } returns
            com.tusuploaderservice.dtos.UserDTO(
                id = UUID.fromString(testOwnerId),
                email = "test@test.com",
                department = "Engineering",
                organization = "Test Org",
                fullName = "Test User",
                role = Role.STAFF,
                deleted = false
            )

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
    fun `getMyFiles should return only files for current user`() {
        val file1 = File(
            id = UUID.randomUUID(),
            ownerId = testOwnerId,
            latestFilename = "test1.txt",
            latestSize = 1000L
        )
        val file2 = File(
            id = UUID.randomUUID(),
            ownerId = "another-owner",
            latestFilename = "test2.txt",
            latestSize = 2000L
        )

        every { fileRepository.findAll() } returns listOf(file1, file2)

        val result = fileService.getMyFiles(FileQuery(page = 0, pageSize = 10))

        assertEquals(1, result.items.size)
        assertEquals(file1.id, result.items[0].id)
    }

    @Test
    fun `getAllFiles should return all non-deleted files`() {
        val file1 = File(
            id = UUID.randomUUID(),
            ownerId = testOwnerId,
            latestFilename = "test1.txt",
            latestSize = 1000L
        )
        val file2 = File(
            id = UUID.randomUUID(),
            ownerId = "another-owner",
            latestFilename = "test2.txt",
            latestSize = 2000L
        )

        every { fileRepository.findAll() } returns listOf(file1, file2)

        val result = fileService.getAllFiles(FileQuery(page = 0, pageSize = 10))

        assertEquals(2, result.items.size)
    }

    @Test
    fun `getDepartmentFiles should return only files matching user department`() {
        val file1 = File(
            id = UUID.randomUUID(),
            ownerId = testOwnerId,
            department = "Engineering",
            latestFilename = "test1.txt"
        )
        val file2 = File(
            id = UUID.randomUUID(),
            ownerId = "another-owner",
            department = "Sales",
            latestFilename = "test2.txt"
        )

        every { userDetailServiceClient.getUserById(UUID.fromString(testOwnerId)) } returns
            com.tusuploaderservice.dtos.UserDTO(
                id = UUID.fromString(testOwnerId),
                email = "test@test.com",
                department = "Engineering",
                organization = "Test Org",
                fullName = "a b",
                deleted = false,
                role = Role.STAFF
            )

        every { fileRepository.findAll() } returns listOf(file1, file2)

        val result = fileService.getDepartmentFiles(FileQuery(page = 0, pageSize = 10))

        assertEquals(1, result.items.size)
        assertEquals(file1.id, result.items[0].id)
    }

    @Test
    fun `getSharedFiles should return only files shared with user`() {
        val file1 = File(
            id = UUID.randomUUID(),
            ownerId = "another-owner",
            latestFilename = "test1.txt"
        )
        val file2 = File(
            id = UUID.randomUUID(),
            ownerId = "another-owner",
            latestFilename = "test2.txt"
        )

        val share = com.tusuploaderservice.models.FileShare(
            file = file1,
            sharedWith = testOwnerId,
            permission = com.tusuploaderservice.models.Permission.READ
        )

        every { fileShareRepository.findBySharedWith(testOwnerId) } returns listOf(share)
        every { fileRepository.findAll() } returns listOf(file1, file2)

        val result = fileService.getSharedFiles(FileQuery(page = 0, pageSize = 10))

        assertEquals(1, result.items.size)
        assertEquals(file1.id, result.items[0].id)
    }

    @Test
    fun `getFilteredFiles should filter by minSize and sort by size DESC`() {
        val file1 = File(
            id = UUID.randomUUID(),
            ownerId = testOwnerId,
            latestFilename = "test1.txt",
            latestSize = 1000L
        )
        val file2 = File(
            id = UUID.randomUUID(),
            ownerId = testOwnerId,
            latestFilename = "test2.txt",
            latestSize = 2000L
        )

        every { fileRepository.findAll() } returns listOf(file1, file2)

        val result = fileService.getFilteredFiles(
            FileQuery(
                minSize = 1500L,
                sort = SortSpec(SortField.SIZE, SortDirection.DESC)
            )
        )

        assertEquals(1, result.items.size)
        assertEquals(file2.id, result.items[0].id)
    }

    @Test
    fun `applyFiltersAndPaginate should return empty items when requested page is out of range`() {
        val currentUserId = testOwnerId
        val f1 = File(
            id = UUID.randomUUID(),
            ownerId = currentUserId,
            latestFilename = "a.txt",
            latestSize = 1000L
        )

        every { fileRepository.findAll() } returns listOf(f1)

        TestSecurityContext.setUser(
            userId = currentUserId,
            roles = listOf("STAFF")
        )

        val params = FileQuery(
            page = 1,
            pageSize = 10,
            minSize = 10_000L
        )

        val result = fileService.getFilteredFiles(params)

        assertEquals(1, result.page)
        assertEquals(10, result.pageSize)
        assertEquals(0L, result.totalElements)
        assertEquals(0, result.totalPages)
        assertTrue(result.items.isEmpty())
    }

    @Test
    fun `getFilteredFiles should use admin path when role is admin`() {
        val f1 = File(
            id = UUID.randomUUID(),
            ownerId = UUID.randomUUID().toString(),
            latestFilename = "a.txt",
            latestSize = 1L
        )
        val f2 = File(
            id = UUID.randomUUID(),
            ownerId = testOwnerId,
            latestFilename = "b.txt",
            latestSize = 2L
        )

        every { fileRepository.findAll() } returns listOf(f1, f2)

        TestSecurityContext.setUser(
            userId = testOwnerId,
            roles = listOf("admin")
        )

        val result = fileService.getFilteredFiles(FileQuery(page = 0, pageSize = 10))

        assertEquals(2, result.items.size)
    }

    @Test
    fun `getFilteredFiles should apply exact filters and filename ascending sort`() {
        val createdAt = Instant.parse("2026-05-10T10:00:00Z")
        val matching = File(
            id = UUID.randomUUID(),
            ownerId = testOwnerId,
            department = "Engineering",
            createdAt = createdAt,
            latestFilename = "alpha.txt",
            latestContentType = "text/plain",
            latestSize = 123L
        )
        val other = File(
            id = UUID.randomUUID(),
            ownerId = testOwnerId,
            department = "Engineering",
            createdAt = createdAt,
            latestFilename = "zeta.pdf",
            latestContentType = "application/pdf",
            latestSize = 999L
        )

        every { fileRepository.findAll() } returns listOf(other, matching)

        val result = fileService.getFilteredFiles(
            FileQuery(
                size = 123L,
                filename = "ALPHA",
                contentType = "TEXT/PLAIN",
                ownerId = testOwnerId,
                department = "Engineering",
                createdAt = createdAt,
                sort = SortSpec(SortField.FILENAME, SortDirection.ASC),
                page = 0,
                pageSize = 10,
            )
        )

        assertEquals(listOf(matching.id), result.items.map { it.id })
        assertEquals(1L, result.totalElements)
        assertEquals(1, result.totalPages)
    }

    @Test
    fun `getFilteredFiles should apply date range and content type ascending sort`() {
        val oldFile = File(
            id = UUID.randomUUID(),
            ownerId = testOwnerId,
            createdAt = Instant.parse("2026-05-01T00:00:00Z"),
            latestFilename = "old.txt",
            latestContentType = "text/plain",
            latestSize = 10L
        )
        val imageFile = File(
            id = UUID.randomUUID(),
            ownerId = testOwnerId,
            createdAt = Instant.parse("2026-05-05T00:00:00Z"),
            latestFilename = "image.png",
            latestContentType = "image/png",
            latestSize = 20L
        )
        val textFile = File(
            id = UUID.randomUUID(),
            ownerId = testOwnerId,
            createdAt = Instant.parse("2026-05-06T00:00:00Z"),
            latestFilename = "text.txt",
            latestContentType = "text/plain",
            latestSize = 30L
        )

        every { fileRepository.findAll() } returns listOf(textFile, oldFile, imageFile)

        val result = fileService.getFilteredFiles(
            FileQuery(
                minSize = 15L,
                maxSize = 40L,
                createdAfter = Instant.parse("2026-05-02T00:00:00Z"),
                createdBefore = Instant.parse("2026-05-07T00:00:00Z"),
                sort = SortSpec(SortField.CONTENT_TYPE, SortDirection.ASC),
                page = 0,
                pageSize = 10,
            )
        )

        assertEquals(listOf(imageFile.id, textFile.id), result.items.map { it.id })
    }

    @Test
    fun `getFilteredFiles should support ascending size and createdAt sorts with pagination`() {
        val first = File(
            id = UUID.randomUUID(),
            ownerId = testOwnerId,
            createdAt = Instant.parse("2026-05-01T00:00:00Z"),
            latestFilename = "first.txt",
            latestSize = 300L
        )
        val second = File(
            id = UUID.randomUUID(),
            ownerId = testOwnerId,
            createdAt = Instant.parse("2026-05-02T00:00:00Z"),
            latestFilename = "second.txt",
            latestSize = 100L
        )
        val third = File(
            id = UUID.randomUUID(),
            ownerId = testOwnerId,
            createdAt = Instant.parse("2026-05-03T00:00:00Z"),
            latestFilename = "third.txt",
            latestSize = 200L
        )

        every { fileRepository.findAll() } returns listOf(first, second, third)

        val bySize = fileService.getFilteredFiles(
            FileQuery(
                sort = SortSpec(SortField.SIZE, SortDirection.ASC),
                page = 1,
                pageSize = 1,
            )
        )
        val byCreatedAt = fileService.getFilteredFiles(
            FileQuery(
                sort = SortSpec(SortField.CREATED_AT, SortDirection.ASC),
                page = 0,
                pageSize = 3,
            )
        )

        assertEquals(listOf(third.id), bySize.items.map { it.id })
        assertEquals(3L, bySize.totalElements)
        assertEquals(3, bySize.totalPages)
        assertEquals(listOf(first.id, second.id, third.id), byCreatedAt.items.map { it.id })
    }

    @Test
    fun `getSharedFiles should return empty response when there are no shares`() {
        every { fileShareRepository.findBySharedWith(testOwnerId) } returns emptyList()

        val result = fileService.getSharedFiles(FileQuery(pageSize = 5))

        assertTrue(result.items.isEmpty())
        assertEquals(5, result.pageSize)
        verify(exactly = 0) { fileRepository.findAll() }
    }
}
