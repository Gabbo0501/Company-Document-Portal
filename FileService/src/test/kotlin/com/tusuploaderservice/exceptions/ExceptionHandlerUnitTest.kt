package com.tusuploaderservice.exceptions

import com.tusuploaderservice.config.TusProperties
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus

class ExceptionHandlerUnitTest {
    private lateinit var handler: ProblemDetailsHandler
    private val tusProperties = mockk<TusProperties>()

    @BeforeEach
    fun setup() {
        every { tusProperties.supportedVersions } returns listOf("1.0.0", "1.1.0")
        every { tusProperties.extensions } returns "creation,expiration"
        handler = ProblemDetailsHandler(tusProperties)
    }

    @Test
    fun `handleTusVersion should return PRECONDITION_FAILED and Tus-Version property`() {
        val ex = TusVersionNotSupportedException()
        val response = handler.handleTusVersion(ex)
        assertEquals(HttpStatus.PRECONDITION_FAILED.value(), response.body?.status)
        assertEquals("Tus version not supported", response.body?.message)
        assertEquals("1.0.0,1.1.0", response.headers.getFirst("Tus-Version"))
    }

    @Test
    fun `handleUploadLength should return BAD_REQUEST`() {
        val ex = UploadLengthMissingException()
        val response = handler.handleUploadLength(ex)
        assertEquals(HttpStatus.BAD_REQUEST.value(), response.statusCodeValue)
        assertEquals("Upload-Length header missing or invalid", response.body?.message)
    }

    @Test
    fun `handleUploadTooLarge should return PAYLOAD_TOO_LARGE`() {
        val ex = UploadTooLargeException()
        val response = handler.handleUploadTooLarge(ex)
        assertEquals(HttpStatus.PAYLOAD_TOO_LARGE.value(), response.statusCodeValue)
        assertEquals("Upload exceeds maximum allowed size", response.body?.message)
    }

    @Test
    fun `handleInvalidMetadata should return BAD_REQUEST`() {
        val ex = InvalidUploadMetadataException()
        val response = handler.handleInvalidMetadata(ex)
        assertEquals(HttpStatus.BAD_REQUEST.value(), response.statusCodeValue)
        assertEquals("Upload-Metadata header is invalid", response.body?.message)
    }

    @Test
    fun `handleUploadNotFound should return NOT_FOUND`() {
        val ex = UploadNotFoundException()
        val response = handler.handleUploadNotFound(ex)
        assertEquals(HttpStatus.NOT_FOUND.value(), response.statusCodeValue)
        assertEquals("Upload not found", response.body?.message)
    }

    @Test
    fun `handleInvalidOffset should return CONFLICT`() {
        val ex = InvalidUploadOffset()
        val response = handler.handleInvalidOffset(ex)
        assertEquals(HttpStatus.CONFLICT.value(), response.statusCodeValue)
        assertEquals("Invalid upload offset", response.body?.message)
    }

    @Test
    fun `handleTusExtension should return PRECONDITION_FAILED and Tus-Extension property`() {
        val ex = TusExtensionNotSupportedException()
        val response = handler.handleTusExtension(ex)
        assertEquals(HttpStatus.PRECONDITION_FAILED.value(), response.statusCodeValue)
        assertEquals("Tus extension not supported", response.body?.message)
        assertEquals("creation,expiration", response.headers.getFirst("Tus-Extension"))
    }

    @Test
    fun `handleChecksumMismatch should return INTERNAL_SERVER_ERROR`() {
        val ex = UploadChecksumMismatchException()
        val response = handler.handleChecksumMismatch(ex)
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR.value(), response.statusCodeValue)
        assertEquals("Upload checksum mismatch", response.body?.message)
    }

    @Test
    fun `handlePersistenceError should return INTERNAL_SERVER_ERROR`() {
        val ex = PersistenceException()
        val response = handler.handlePersistenceError(ex)
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR.value(), response.statusCodeValue)
        assertEquals("Failed to communicate with the persistence layer", response.body?.message)
    }

    @Test
    fun `handleStorageCleanup should return INTERNAL_SERVER_ERROR`() {
        val ex = StorageCleanupException()
        val response = handler.handleStorageCleanup(ex)
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR.value(), response.statusCodeValue)
        assertEquals("Failed to clean up storage resources", response.body?.message)
    }

    @Test
    fun `handleStorageNotFound should return NOT_FOUND`() {
        val ex = StorageNotFoundException()
        val response = handler.handleStorageNotFound(ex)
        assertEquals(HttpStatus.NOT_FOUND.value(), response.statusCodeValue)
        assertEquals("Object not found on storage", response.body?.message)
    }

    @Test
    fun `handleStorageException should return INTERNAL_SERVER_ERROR`() {
        val ex = StorageException()
        val response = handler.handleStorageException(ex)
        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR.value(), response.statusCodeValue)
        assertEquals("Storage error", response.body?.message)
    }

    @Test
    fun `handleFileNotFoundException should return NOT_FOUND`() {
        val ex = FileNotFoundException()
        val response = handler.handleFileNotFoundException(ex)
        assertEquals(HttpStatus.NOT_FOUND.value(), response.statusCodeValue)
        assertEquals("File not found", response.body?.message)
    }

    @Test
    fun `handleInvalidFileName should return BAD_REQUEST`() {
        val ex = InvalidFileNameException()
        val response = handler.handleInvalidFileName(ex)
        assertEquals(HttpStatus.BAD_REQUEST.value(), response.statusCodeValue)
        assertEquals("FileName is invalid", response.body?.message)
    }

    @Test
    fun `handleUserNotFound should return NOT_FOUND`() {
        val ex = UserNotFoundException()
        val response = handler.handleUserNotFound(ex)
        assertEquals(HttpStatus.NOT_FOUND.value(), response.statusCodeValue)
        assertEquals("User not found", response.body?.message)
    }

    @Test
    fun `handleShareAlreadyExists should return CONFLICT`() {
        val ex = ShareAlreadyExistsException()
        val response = handler.handleShareAlreadyExists(ex)
        assertEquals(HttpStatus.CONFLICT.value(), response.statusCodeValue)
        assertEquals("Share already exists", response.body?.message)
    }

    @Test
    fun `handleInvalidUserId should return BAD_REQUEST`() {
        val ex = InvalidUserIdException()
        val response = handler.handleInvalidUserId(ex)
        assertEquals(HttpStatus.BAD_REQUEST.value(), response.statusCodeValue)
        assertEquals("Invalid user ID", response.body?.message)
    }

    @Test
    fun `handleInvalidAiAnalysisState should return BAD_REQUEST`() {
        val ex = InvalidAiAnalysisStateException()
        val response = handler.handleInvalidAiAnalysisState(ex)
        assertEquals(HttpStatus.BAD_REQUEST.value(), response.statusCodeValue)
        assertEquals("Invalid AI analysis state for requested operation", response.body?.message)
    }
}
