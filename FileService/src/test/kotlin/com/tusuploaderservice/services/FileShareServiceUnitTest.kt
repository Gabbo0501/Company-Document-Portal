package com.tusuploaderservice.services

import com.tusuploaderservice.dtos.FileShareDTO
import com.tusuploaderservice.dtos.Role
import com.tusuploaderservice.dtos.UserDTO
import com.tusuploaderservice.exceptions.*
import com.tusuploaderservice.models.File
import com.tusuploaderservice.models.FileShare
import com.tusuploaderservice.models.FileVersion
import com.tusuploaderservice.models.Permission
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.repositories.FileShareRepository
import com.tusuploaderservice.security.TestSecurityContext
import io.mockk.*
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.*

class FileShareServiceUnitTest {

    private lateinit var fileShareRepository: FileShareRepository
    private lateinit var fileRepository: FileRepository
    private lateinit var userDetailServiceClient: UserDetailServiceClient

    private lateinit var fileShareService: FileShareService

    private val ownerId = UUID.randomUUID().toString()
    private val currentUserDept = "Engineering"
    private val fileId = UUID.randomUUID()
    private val otherUserIdStr = UUID.randomUUID().toString()

    @BeforeEach
    fun setup() {
        fileShareRepository = mockk()
        fileRepository = mockk()
        userDetailServiceClient = mockk()

        every { fileShareRepository.findByFileIdAndSharedWith(any(), any()) } returns null
        every { userDetailServiceClient.userExists(any()) } returns true
        every { userDetailServiceClient.getUserById(any()) } answers {
            val uuid = firstArg<UUID>()
            UserDTO(
                id = uuid,
                email = "t@test.com",
                department = currentUserDept,
                organization = "Test Org",
                fullName = "Test",
                deleted = false,
                role = Role.STAFF
            )
        }
        every { userDetailServiceClient.getUserById(UUID.fromString(otherUserIdStr)) } returns
            UserDTO(
                id = UUID.fromString(otherUserIdStr),
                email = "t2@test.com",
                department = currentUserDept,
                organization = "Test Org",
                fullName = "Other",
                deleted = false,
                role = Role.STAFF
            )

        fileShareService = FileShareService(
            fileShareRepository = fileShareRepository,
            fileRepository = fileRepository,
            userDetailServiceClient = userDetailServiceClient
        )

        TestSecurityContext.clear()
    }

    @AfterEach
    fun tearDown() {
        clearAllMocks()
        TestSecurityContext.clear()
    }

    private fun stubFile(department: String? = currentUserDept, owner: String = ownerId): File {
        val version = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            objectKey = "obj",
            filename = "doc.txt",
            contentType = "text/plain",
            size = 1L,
            checksum = "abc"
        )
        return File(
            id = fileId,
            ownerId = owner,
            department = department,
            currentVersion = version,
            latestFilename = "doc.txt",
            latestContentType = "text/plain",
            latestSize = 1L
        )
    }

    @Test
    fun `createShare throws AccessDenied when user is not owner plus admin plus manager of department`() {
        val file = stubFile(department = "Engineering", owner = UUID.randomUUID().toString())
        every { fileRepository.findById(fileId) } returns Optional.of(file)

        TestSecurityContext.setUser(ownerId, roles = listOf("staff"))

        val ex = assertThrows<AccessDeniedException> {
            fileShareService.createShare(
                fileId = fileId,
                userId = otherUserIdStr,
                permission = Permission.READ
            )
        }
        assertTrue(ex.message!!.contains("create shares", ignoreCase = true))
    }

    @Test
    fun `createShare throws InvalidUserIdException when userId is not UUID`() {
        val file = stubFile()
        every { fileRepository.findById(fileId) } returns Optional.of(file)

        TestSecurityContext.setUser(ownerId, roles = listOf("admin"))

        assertThrows<InvalidUserIdException> {
            fileShareService.createShare(
                fileId = fileId,
                userId = "not-a-uuid",
                permission = Permission.READ
            )
        }
    }

    @Test
    fun `createShare throws UserNotFoundException when recipient does not exist in user service`() {
        val file = stubFile()
        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { userDetailServiceClient.userExists(any()) } returns false

        TestSecurityContext.setUser(ownerId, roles = listOf("admin"))

        assertThrows<UserNotFoundException> {
            fileShareService.createShare(
                fileId = fileId,
                userId = otherUserIdStr,
                permission = Permission.READ
            )
        }
    }

    @Test
    fun `createShare throws ShareAlreadyExistsException when share already exists`() {
        val file = stubFile()
        every { fileRepository.findById(fileId) } returns Optional.of(file)

        val existing = FileShare(
            id = UUID.randomUUID(),
            file = file,
            sharedWith = otherUserIdStr,
            permission = Permission.READ
        )
        every { fileShareRepository.findByFileIdAndSharedWith(fileId, otherUserIdStr) } returns existing

        TestSecurityContext.setUser(ownerId, roles = listOf("admin"))

        assertThrows<ShareAlreadyExistsException> {
            fileShareService.createShare(
                fileId = fileId,
                userId = otherUserIdStr,
                permission = Permission.READ
            )
        }
    }

    @Test
    fun `createShare succeeds when admin creates share`() {
        val file = stubFile()
        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { fileShareRepository.findByFileIdAndSharedWith(fileId, otherUserIdStr) } returns null

        val toSave = slot<FileShare>()
        val saved = FileShare(
            id = UUID.randomUUID(),
            file = file,
            sharedWith = otherUserIdStr,
            permission = Permission.READ
        )
        every { fileShareRepository.save(capture(toSave)) } returns saved

        TestSecurityContext.setUser(ownerId, roles = listOf("admin"))

        val dto: FileShareDTO = fileShareService.createShare(
            fileId = fileId,
            userId = otherUserIdStr,
            permission = Permission.READ
        )

        assertNotNull(dto)
        assertNotNull(dto.sharedWith)
        assertEquals(UUID.fromString(otherUserIdStr), dto.sharedWith?.id)
        assertEquals(Permission.READ, dto.permission)
    }

    @Test
    fun `getSharesForFile throws FileNotFoundException when file doesn't exist`() {
        every { fileRepository.existsById(fileId) } returns false

        TestSecurityContext.setUser(ownerId, roles = listOf("admin"))

        assertThrows<FileNotFoundException> {
            fileShareService.getSharesForFile(fileId)
        }
    }

    @Test
    fun `getSharesForFile throws AccessDenied for non-owner non-admin when not manager of department`() {
        val file = stubFile(department = "Engineering", owner = UUID.randomUUID().toString())
        every { fileRepository.existsById(fileId) } returns true
        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { userDetailServiceClient.getUserById(any()) } returns UserDTO(
            id = UUID.fromString(ownerId),
            email = "x@test.com",
            department = "Sales",
            organization = "Test Org",
            fullName = "X",
            deleted = false,
            role = Role.STAFF
        )
        every { fileShareRepository.findByFileId(fileId) } returns emptyList()

        TestSecurityContext.setUser(ownerId, roles = listOf("manager"))

        assertThrows<AccessDeniedException> {
            fileShareService.getSharesForFile(fileId)
        }
    }

    @Test
    fun `getSharesForFile returns only own share for share recipient`() {
        val file = stubFile(department = "Engineering", owner = UUID.randomUUID().toString())
        val ownShare = FileShare(
            id = UUID.randomUUID(),
            file = file,
            sharedWith = otherUserIdStr,
            permission = Permission.WRITE
        )

        every { fileRepository.existsById(fileId) } returns true
        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { userDetailServiceClient.getUserById(UUID.fromString(otherUserIdStr)) } returns UserDTO(
            id = UUID.fromString(otherUserIdStr),
            email = "shared@test.com",
            department = "Sales",
            organization = "Test Org",
            fullName = "Shared User",
            role = Role.STAFF,
            deleted = false
        )
        every { fileShareRepository.findByFileIdAndSharedWith(fileId, otherUserIdStr) } returns ownShare
        every { fileShareRepository.findByFileId(fileId) } returns listOf(
            ownShare,
            FileShare(file = file, sharedWith = UUID.randomUUID().toString(), permission = Permission.READ)
        )

        TestSecurityContext.setUser(otherUserIdStr, roles = listOf("staff"))

        val shares = fileShareService.getSharesForFile(fileId)

        assertEquals(1, shares.size)
        assertEquals(UUID.fromString(otherUserIdStr), shares.first().sharedWith?.id)
        assertEquals(Permission.WRITE, shares.first().permission)
        verify(exactly = 0) { fileShareRepository.findByFileId(fileId) }
    }

    @Test
    fun `deleteShare succeeds when admin and recipient share exists`() {
        val file = stubFile()
        val shareId = UUID.randomUUID()
        val share = FileShare(
            id = shareId,
            file = file,
            sharedWith = ownerId, // recipient is current user -> allow
            permission = Permission.READ
        )

        every { fileRepository.existsById(fileId) } returns true
        every { fileRepository.findById(fileId) } returns Optional.of(file)
        every { fileShareRepository.findById(shareId) } returns Optional.of(share)
        every { fileShareRepository.deleteByFileIdAndId(fileId, shareId) } returns 1

        TestSecurityContext.setUser(ownerId, roles = listOf("admin"))

        fileShareService.deleteShare(fileId = fileId, shareId = shareId)

        verify(exactly = 1) { fileShareRepository.deleteByFileIdAndId(fileId, shareId) }
    }
}
