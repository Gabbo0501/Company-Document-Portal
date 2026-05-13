package com.tusuploaderservice.dtos

import com.tusuploaderservice.models.*
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.core.io.InputStreamResource
import org.springframework.http.MediaType
import java.io.ByteArrayInputStream
import java.time.Instant
import java.util.UUID

class DTOsUnitTest {

    /* DownloadPayload Tests */

    @Test
    fun `DownloadPayload should contain all fields`() {
        val inputStream = ByteArrayInputStream("test content".toByteArray())
        val resource = InputStreamResource(inputStream)
        val payload = DownloadPayload(
            resource = resource,
            contentType = MediaType.APPLICATION_PDF,
            contentLength = 12345L,
            filename = "test.pdf"
        )

        assertEquals(resource, payload.resource)
        assertEquals(MediaType.APPLICATION_PDF, payload.contentType)
        assertEquals(12345L, payload.contentLength)
        assertEquals("test.pdf", payload.filename)
    }

    @Test
    fun `DownloadPayload should handle null contentLength`() {
        val inputStream = ByteArrayInputStream("test".toByteArray())
        val resource = InputStreamResource(inputStream)
        val payload = DownloadPayload(
            resource = resource,
            contentType = MediaType.TEXT_PLAIN,
            contentLength = null,
            filename = "file.txt"
        )

        assertNull(payload.contentLength)
        assertEquals("file.txt", payload.filename)
    }

    /* FileDTO Tests */

    @Test
    fun `FileDTO should contain all fields`() {
        val id = UUID.randomUUID()
        val now = Instant.now()
        val version = FileVersion(
            id = UUID.randomUUID(),
            versionNumber = 1,
            filename = "test.txt"
        )

        val dto = FileDTO(
            id = id,
            ownerId = "user123",
            department = "Engineering",
            organization = "Test Org",
            currentVersion = version,
            latestFileName = "test.txt",
            latestChecksum = "abc123",
            latestContentType = "text/plain",
            latestSize = 1024L,
            sharingRulesJson = "{}",
            versions = mutableListOf(version),
            createdAt = now,
            updatedAt = now
        )

        assertEquals(id, dto.id)
        assertEquals("user123", dto.ownerId)
        assertEquals(version, dto.currentVersion)
        assertEquals("test.txt", dto.latestFileName)
        assertEquals("abc123", dto.latestChecksum)
        assertEquals("text/plain", dto.latestContentType)
        assertEquals(1024L, dto.latestSize)
        assertEquals("{}", dto.sharingRulesJson)
        assertEquals(1, dto.versions.size)
    }

    @Test
    fun `File toDTO should map all fields correctly`() {
        val fileId = UUID.randomUUID()
        val now = Instant.now()
        val file = File(
            id = fileId,
            ownerId = "owner123",
            department = "Engineering",
            latestFilename = "document.pdf",
            latestChecksum = "checksum123",
            latestContentType = "application/pdf",
            latestSize = 5000L,
            sharingRulesJson = "{\"rule\": \"value\"}",
            createdAt = now,
            updatedAt = now
        )

        val dto = file.toDTO()

        assertEquals(fileId, dto.id)
        assertEquals("owner123", dto.ownerId)
        assertEquals("document.pdf", dto.latestFileName)
        assertEquals("checksum123", dto.latestChecksum)
        assertEquals("application/pdf", dto.latestContentType)
        assertEquals(5000L, dto.latestSize)
        assertEquals("{\"rule\": \"value\"}", dto.sharingRulesJson)
    }

    /* FileShareDTO Tests */

    @Test
    fun `FileShareDTO should contain all fields`() {
        val id = UUID.randomUUID()
        val fileId = UUID.randomUUID()
        val now = Instant.now()
        val fileDto = FileDTO(
            id = fileId,
            ownerId = "ownerX",
            department = "Engineering",
            organization = "Test Org",
            currentVersion = null,
            latestFileName = "f.txt",
            latestChecksum = null,
            latestContentType = null,
            latestSize = null,
            sharingRulesJson = null,
            versions = mutableListOf(),
            createdAt = now,
            updatedAt = now
        )

        val userDto = UserDTO(
            id = UUID.randomUUID(),
            email = "user456@example.com",
            fullName = "User 456",
            department = "Engineering",
            organization = "Test Org",
            deleted = false,
            role = Role.STAFF
        )

        val dto = FileShareDTO(
            id = id,
            file = fileDto,
            sharedWith = userDto,
            permission = Permission.READ,
            createdAt = now,
            updatedAt = now
        )

        assertEquals(id, dto.id)
        assertEquals(fileId, dto.file?.id)
        assertEquals("user456@example.com", dto.sharedWith?.email)
        assertEquals(Permission.READ, dto.permission)
        assertEquals(now, dto.createdAt)
        assertEquals(now, dto.updatedAt)
    }

    @Test
    fun `CreateFileShareDTO should contain userId and permission`() {
        val dto = CreateFileShareDTO(
            userId = "user789",
            permission = Permission.WRITE
        )

        assertEquals("user789", dto.userId)
        assertEquals(Permission.WRITE, dto.permission)
    }

    @Test
    fun `FileShare toDTO should map all fields correctly`() {
        val shareId = UUID.randomUUID()
        val fileId = UUID.randomUUID()
        val file = File(id = fileId, ownerId = "owner123", department = "Engineering")
        val now = Instant.now()

        val fileShare = FileShare(
            id = shareId,
            file = file,
            sharedWith = "user999",
            permission = Permission.WRITE,
            createdAt = now,
            updatedAt = now
        )
        val userDto = UserDTO(
            id = UUID.randomUUID(),
            email = "user999@example.com",
            fullName = "User 999",
            department = "Engineering",
            organization = "Test Org",
            deleted = false,
            role = Role.STAFF
        )

        val dto = fileShare.toDTO(user = userDto, file = file.toDTO())

        assertEquals(shareId, dto.id)
        assertEquals(fileId, dto.file?.id)
        assertEquals("user999@example.com", dto.sharedWith?.email)
        assertEquals(Permission.WRITE, dto.permission)
        assertEquals(now, dto.createdAt)
        assertEquals(now, dto.updatedAt)
    }

    @Test
    fun `FileShare toDTO should handle null file`() {
        val shareId = UUID.randomUUID()
        val now = Instant.now()

        val fileShare = FileShare(
            id = shareId,
            file = null,
            sharedWith = "user999",
            permission = Permission.READ,
            createdAt = now,
            updatedAt = now
        )

        val userDto = UserDTO(
            id = UUID.randomUUID(),
            email = "user999@example.com",
            fullName = "User 999",
            department = "Engineering",
            organization = "Test Org",
            deleted = false,
            role = Role.STAFF
        )

        val dto = fileShare.toDTO(user = userDto)

        assertEquals(shareId, dto.id)
        assertNull(dto.file)
        assertEquals("user999@example.com", dto.sharedWith?.email)
    }

    /* PaginatedResponse Tests */

    @Test
    fun `PaginatedResponse should contain all pagination data`() {
        val items = listOf("item1", "item2", "item3")
        val response = PaginatedResponse(
            items = items,
            page = 0,
            pageSize = 10,
            totalElements = 23L,
            totalPages = 3
        )

        assertEquals(3, response.items.size)
        assertEquals(0, response.page)
        assertEquals(10, response.pageSize)
        assertEquals(23L, response.totalElements)
        assertEquals(3, response.totalPages)
    }

    @Test
    fun `PaginatedResponse should handle empty items`() {
        val response = PaginatedResponse<String>(
            items = emptyList(),
            page = 0,
            pageSize = 10,
            totalElements = 0L,
            totalPages = 0
        )

        assertTrue(response.items.isEmpty())
        assertEquals(0L, response.totalElements)
    }

    /* UploadDTO Tests */

    @Test
    fun `UploadDTO should contain all fields`() {
        val id = UUID.randomUUID()
        val now = Instant.now()

        val dto = UploadDTO(
            id = id,
            ownerId = "owner123",
            department = "Engineering",
            organization = "Test Org",
            size = 10000L,
            totalOffset = 5000L,
            metaFileName = "upload.zip",
            metaContentType = "application/zip",
            metaChecksum = "checksum789",
            status = UploadStatus.UPLOADING,
            metadata = "{\"key\": \"value\"}",
            createdAt = now,
            tempObjectKey = "temp/key123",
            mergeMode = MergeMode.SERVER_SIDE
        )

        assertEquals(id, dto.id)
        assertEquals("owner123", dto.ownerId)
        assertEquals("Engineering", dto.department)
        assertEquals("Test Org", dto.organization)
        assertEquals(10000L, dto.size)
        assertEquals(5000L, dto.totalOffset)
        assertEquals("upload.zip", dto.metaFileName)
        assertEquals("application/zip", dto.metaContentType)
        assertEquals("checksum789", dto.metaChecksum)
        assertEquals(UploadStatus.UPLOADING, dto.status)
        assertEquals("{\"key\": \"value\"}", dto.metadata)
        assertEquals(now, dto.createdAt)
        assertEquals("temp/key123", dto.tempObjectKey)
        assertEquals(MergeMode.SERVER_SIDE, dto.mergeMode)
    }

    @Test
    fun `Upload toDTO should map all fields correctly`() {
        val uploadId = UUID.randomUUID()
        val now = Instant.now()

        val upload = Upload(
            id = uploadId,
            size = 20000L,
            totalOffset = 15000L,
            metaFileName = "data.csv",
            metaContentType = "text/csv",
            metaChecksum = "abc456",
            status = UploadStatus.COMPLETED,
            metadata = "{\"author\": \"test\"}",
            tempObjectKey = "temp/abc",
            mergeMode = MergeMode.CLIENT_SIDE,
            ownerId = "owner123",
            department = "Engineering",
            organization = "Test Org",
            createdAt = now
        )

        val dto = upload.toDTO()

        assertEquals(uploadId, dto.id)
        assertEquals("owner123", dto.ownerId)
        assertEquals("Engineering", dto.department)
        assertEquals("Test Org", dto.organization)
        assertEquals(20000L, dto.size)
        assertEquals(15000L, dto.totalOffset)
        assertEquals("data.csv", dto.metaFileName)
        assertEquals("text/csv", dto.metaContentType)
        assertEquals("abc456", dto.metaChecksum)
        assertEquals(UploadStatus.COMPLETED, dto.status)
        assertEquals("{\"author\": \"test\"}", dto.metadata)
        assertEquals("temp/abc", dto.tempObjectKey)
        assertEquals(MergeMode.CLIENT_SIDE, dto.mergeMode)
    }

    /* MetadataUpdate Tests */

    @Test
    fun `MetadataUpdate should handle all fields`() {
        val update = MetadataUpdate(
            filename = "newname.txt",
            metadata = "{\"updated\": true}"
        )

        assertEquals("newname.txt", update.filename)
        assertEquals("{\"updated\": true}", update.metadata)
    }

    @Test
    fun `MetadataUpdate should handle null fields`() {
        val update = MetadataUpdate()

        assertNull(update.filename)
        assertNull(update.metadata)
    }

    @Test
    fun `MetadataUpdate should handle partial updates`() {
        val update1 = MetadataUpdate(filename = "only-filename.txt")
        assertEquals("only-filename.txt", update1.filename)
        assertNull(update1.metadata)

        val update2 = MetadataUpdate(metadata = "{\"only\": \"metadata\"}")
        assertNull(update2.filename)
        assertEquals("{\"only\": \"metadata\"}", update2.metadata)
    }

    /* Enum Tests */

    @Test
    fun `Permission enum should have all expected values`() {
        assertEquals(Permission.READ, Permission.valueOf("READ"))
        assertEquals(Permission.WRITE, Permission.valueOf("WRITE"))
    }

    @Test
    fun `UploadStatus enum should have all expected values`() {
        assertEquals(UploadStatus.PENDING, UploadStatus.valueOf("PENDING"))
        assertEquals(UploadStatus.UPLOADING, UploadStatus.valueOf("UPLOADING"))
        assertEquals(UploadStatus.COMPLETED, UploadStatus.valueOf("COMPLETED"))
        assertEquals(UploadStatus.FAILED, UploadStatus.valueOf("FAILED"))
    }

    @Test
    fun `MergeMode enum should have all expected values`() {
        assertEquals(MergeMode.SERVER_SIDE, MergeMode.valueOf("SERVER_SIDE"))
        assertEquals(MergeMode.CLIENT_SIDE, MergeMode.valueOf("CLIENT_SIDE"))
    }
}
