package com.tusuploaderservice.models

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class ModelsUnitTest {

    /* File Model Tests */

    @Test
    fun `File should be created with all fields`() {
        val fileId = UUID.randomUUID()
        val versionId = UUID.randomUUID()
        val version = FileVersion(id = versionId, versionNumber = 1)
        val now = Instant.now()

        val file = File(
            id = fileId,
            ownerId = "owner123",
            currentVersion = version,
            latestFilename = "document.pdf",
            latestChecksum = "checksum123",
            latestContentType = "application/pdf",
            latestSize = 5000L,
            sharingRulesJson = "{}",
            versions = mutableListOf(version),
            createdAt = now,
            updatedAt = now
        )

        assertEquals(fileId, file.id)
        assertEquals("owner123", file.ownerId)
        assertEquals(version, file.currentVersion)
        assertEquals("document.pdf", file.latestFilename)
        assertEquals("checksum123", file.latestChecksum)
        assertEquals("application/pdf", file.latestContentType)
        assertEquals(5000L, file.latestSize)
        assertEquals("{}", file.sharingRulesJson)
        assertEquals(1, file.versions.size)
    }

    @Test
    fun `File should be created with minimal fields`() {
        val file = File(
            ownerId = "owner456"
        )

        assertNull(file.id)
        assertEquals("owner456", file.ownerId)
        assertNull(file.currentVersion)
        assertNull(file.latestFilename)
        assertTrue(file.versions.isEmpty())
    }

    @Test
    fun `File should allow updating versions list`() {
        val file = File(ownerId = "owner")
        val version1 = FileVersion(versionNumber = 1, filename = "v1.txt")
        val version2 = FileVersion(versionNumber = 2, filename = "v2.txt")

        file.versions.add(version1)
        file.versions.add(version2)

        assertEquals(2, file.versions.size)
        assertEquals("v1.txt", file.versions[0].filename)
        assertEquals("v2.txt", file.versions[1].filename)
    }

    /* FileVersion Model Tests */

    @Test
    fun `FileVersion should be created with all fields`() {
        val versionId = UUID.randomUUID()
        val fileId = UUID.randomUUID()
        val file = File(id = fileId, ownerId = "owner")
        val now = Instant.now()

        val version = FileVersion(
            id = versionId,
            file = file,
            versionNumber = 3,
            size = 2048L,
            checksum = "md5checksum",
            contentType = "text/plain",
            filename = "test.txt",
            objectKey = "uploads/test.txt",
            uploadDate = now,
            createdAt = now
        )

        assertEquals(versionId, version.id)
        assertEquals(file, version.file)
        assertEquals(3, version.versionNumber)
        assertEquals(2048L, version.size)
        assertEquals("md5checksum", version.checksum)
        assertEquals("text/plain", version.contentType)
        assertEquals("test.txt", version.filename)
        assertEquals("uploads/test.txt", version.objectKey)
        assertEquals(now, version.uploadDate)
    }

    @Test
    fun `FileVersion should have default values`() {
        val file = File(ownerId = "owner")
        val version = FileVersion(file = file)

        assertNull(version.id)
        assertEquals(0, version.versionNumber)
        assertEquals(0L, version.size)
        assertEquals("", version.checksum)
        assertEquals("application/octet-stream", version.contentType)
        assertEquals("", version.filename)
        assertEquals("", version.objectKey)
        assertNotNull(version.uploadDate)
    }

    /* Upload Model Tests */

    @Test
    fun `Upload should be created with all fields`() {
        val uploadId = UUID.randomUUID()
        val fileId = UUID.randomUUID()
        val targetFile = File(id = fileId, ownerId = "owner")
        val now = Instant.now()
        val expiresAt = now.plusSeconds(3600)

        val upload = Upload(
            id = uploadId,
            status = UploadStatus.UPLOADING,
            mergeMode = MergeMode.CLIENT_SIDE,
            size = 10000L,
            totalOffset = 5000L,
            metadata = "{\"key\": \"value\"}",
            metaFileName = "upload.zip",
            metaContentType = "application/zip",
            metaChecksum = "checksum789",
            tempObjectKey = "temp/upload123",
            targetFile = targetFile,
            ownerId = "owner123",
            department = "Engineering",
            organization = "Test Org",
            createdAt = now,
            updatedAt = now,
            expiresAt = expiresAt
        )

        assertEquals(uploadId, upload.id)
        assertEquals(UploadStatus.UPLOADING, upload.status)
        assertEquals(MergeMode.CLIENT_SIDE, upload.mergeMode)
        assertEquals(10000L, upload.size)
        assertEquals(5000L, upload.totalOffset)
        assertEquals("{\"key\": \"value\"}", upload.metadata)
        assertEquals("upload.zip", upload.metaFileName)
        assertEquals("application/zip", upload.metaContentType)
        assertEquals("checksum789", upload.metaChecksum)
        assertEquals("temp/upload123", upload.tempObjectKey)
        assertEquals(targetFile, upload.targetFile)
        assertEquals("owner123", upload.ownerId)
        assertEquals("Engineering", upload.department)
        assertEquals("Test Org", upload.organization)
        assertEquals(expiresAt, upload.expiresAt)
    }

    @Test
    fun `Upload should have default values`() {
        val upload = Upload()

        assertNull(upload.id)
        assertEquals(UploadStatus.PENDING, upload.status)
        assertEquals(MergeMode.SERVER_SIDE, upload.mergeMode)
        assertEquals(0L, upload.size)
        assertEquals(0L, upload.totalOffset)
        assertNull(upload.metadata)
        assertNull(upload.targetFile)
    }

    @Test
    fun `Upload status should be updatable`() {
        val upload = Upload(status = UploadStatus.PENDING)
        assertEquals(UploadStatus.PENDING, upload.status)

        upload.status = UploadStatus.UPLOADING
        assertEquals(UploadStatus.UPLOADING, upload.status)

        upload.status = UploadStatus.COMPLETED
        assertEquals(UploadStatus.COMPLETED, upload.status)
    }

    @Test
    fun `Upload offset should be updatable`() {
        val upload = Upload(size = 10000L, totalOffset = 0L)
        assertEquals(0L, upload.totalOffset)

        upload.totalOffset = 5000L
        assertEquals(5000L, upload.totalOffset)

        upload.totalOffset = 10000L
        assertEquals(10000L, upload.totalOffset)
    }

    /* FileShare Model Tests */

    @Test
    fun `FileShare should be created with all fields`() {
        val shareId = UUID.randomUUID()
        val fileId = UUID.randomUUID()
        val file = File(id = fileId, ownerId = "owner")
        val now = Instant.now()

        val share = FileShare(
            id = shareId,
            file = file,
            sharedWith = "user789",
            permission = Permission.WRITE,
            createdAt = now,
            updatedAt = now
        )

        assertEquals(shareId, share.id)
        assertEquals(file, share.file)
        assertEquals("user789", share.sharedWith)
        assertEquals(Permission.WRITE, share.permission)
        assertEquals(now, share.createdAt)
        assertEquals(now, share.updatedAt)
    }

    @Test
    fun `FileShare should have default values`() {
        val share = FileShare()

        assertNull(share.id)
        assertNull(share.file)
        assertEquals("", share.sharedWith)
        assertEquals(Permission.READ, share.permission)
        assertNotNull(share.createdAt)
        assertNotNull(share.updatedAt)
    }

    @Test
    fun `FileShare permission should be updatable`() {
        val share = FileShare(permission = Permission.READ)
        assertEquals(Permission.READ, share.permission)

        share.permission = Permission.WRITE
        assertEquals(Permission.WRITE, share.permission)
    }

    /* Enum Tests */

    @Test
    fun `UploadStatus should have all values`() {
        val statuses = UploadStatus.entries
        assertTrue(statuses.contains(UploadStatus.PENDING))
        assertTrue(statuses.contains(UploadStatus.UPLOADING))
        assertTrue(statuses.contains(UploadStatus.COMPLETED))
        assertTrue(statuses.contains(UploadStatus.FAILED))
    }

    @Test
    fun `MergeMode should have all values`() {
        val modes = MergeMode.entries
        assertTrue(modes.contains(MergeMode.SERVER_SIDE))
        assertTrue(modes.contains(MergeMode.CLIENT_SIDE))
    }

    @Test
    fun `Permission should have all values`() {
        val permissions = Permission.entries
        assertTrue(permissions.contains(Permission.READ))
        assertTrue(permissions.contains(Permission.WRITE))
    }

    /* Relationship Tests */

    @Test
    fun `File should maintain bidirectional relationship with FileVersion`() {
        val file = File(ownerId = "owner")
        val version1 = FileVersion(file = file, versionNumber = 1, filename = "v1.txt")
        val version2 = FileVersion(file = file, versionNumber = 2, filename = "v2.txt")

        file.versions.add(version1)
        file.versions.add(version2)

        assertEquals(2, file.versions.size)
        assertEquals(file, version1.file)
        assertEquals(file, version2.file)
    }

    @Test
    fun `Upload should reference target File`() {
        val file = File(id = UUID.randomUUID(), ownerId = "owner")
        val upload = Upload(
            targetFile = file,
            metaFileName = "newversion.txt"
        )

        assertNotNull(upload.targetFile)
        assertEquals(file, upload.targetFile)
        assertEquals("owner", upload.targetFile?.ownerId)
    }

    @Test
    fun `FileShare should reference File`() {
        val file = File(id = UUID.randomUUID(), ownerId = "owner123")
        val share = FileShare(
            file = file,
            sharedWith = "user456",
            permission = Permission.READ
        )

        assertNotNull(share.file)
        assertEquals(file, share.file)
        assertEquals("owner123", share.file?.ownerId)
    }
}
