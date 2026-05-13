package com.tusuploaderservice.exceptions

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

class ExceptionsUnitTest {

    /* UPLOAD EXCEPTIONS */

    @Test
    fun `TusVersionNotSupportedException should contain default message`() {
        val exception = TusVersionNotSupportedException()
        assertEquals("Tus version not supported", exception.message)
    }

    @Test
    fun `TusVersionNotSupportedException should contain custom message`() {
        val customMessage = "Version 2.0 not supported"
        val exception = TusVersionNotSupportedException(customMessage)
        assertEquals(customMessage, exception.message)
    }

    @Test
    fun `UploadLengthMissingException should contain default message`() {
        val exception = UploadLengthMissingException()
        assertEquals("Upload-Length header missing or invalid", exception.message)
    }

    @Test
    fun `UploadLengthMissingException should contain custom message`() {
        val customMessage = "Missing required header"
        val exception = UploadLengthMissingException(customMessage)
        assertEquals(customMessage, exception.message)
    }

    @Test
    fun `UploadTooLargeException should contain default message`() {
        val exception = UploadTooLargeException()
        assertEquals("Upload exceeds maximum allowed size", exception.message)
    }

    @Test
    fun `UploadTooLargeException should contain custom message`() {
        val customMessage = "File size exceeds 100MB limit"
        val exception = UploadTooLargeException(customMessage)
        assertEquals(customMessage, exception.message)
    }

    @Test
    fun `InvalidUploadMetadataException should contain default message`() {
        val exception = InvalidUploadMetadataException()
        assertEquals("Upload-Metadata header is invalid", exception.message)
    }

    @Test
    fun `InvalidUploadMetadataException should contain custom message`() {
        val customMessage = "Metadata format incorrect"
        val exception = InvalidUploadMetadataException(customMessage)
        assertEquals(customMessage, exception.message)
    }

    @Test
    fun `UploadNotFoundException should contain default message`() {
        val exception = UploadNotFoundException()
        assertEquals("Upload not found", exception.message)
    }

    @Test
    fun `UploadNotFoundException should contain custom message`() {
        val customMessage = "Upload with ID abc123 not found"
        val exception = UploadNotFoundException(customMessage)
        assertEquals(customMessage, exception.message)
    }

    @Test
    fun `InvalidUploadOffset should contain default message`() {
        val exception = InvalidUploadOffset()
        assertEquals("Invalid upload offset", exception.message)
    }

    @Test
    fun `InvalidUploadOffset should contain custom message`() {
        val customMessage = "Offset mismatch: expected 1000, got 500"
        val exception = InvalidUploadOffset(customMessage)
        assertEquals(customMessage, exception.message)
    }

    @Test
    fun `TusExtensionNotSupportedException should contain default message`() {
        val exception = TusExtensionNotSupportedException()
        assertEquals("Tus extension not supported", exception.message)
    }

    @Test
    fun `TusExtensionNotSupportedException should contain custom message`() {
        val customMessage = "Extension 'expiration' not supported"
        val exception = TusExtensionNotSupportedException(customMessage)
        assertEquals(customMessage, exception.message)
    }

    @Test
    fun `UploadChecksumMismatchException should contain default message`() {
        val exception = UploadChecksumMismatchException()
        assertEquals("Upload checksum mismatch", exception.message)
    }

    @Test
    fun `UploadChecksumMismatchException should contain custom message`() {
        val customMessage = "Checksum validation failed"
        val exception = UploadChecksumMismatchException(customMessage)
        assertEquals(customMessage, exception.message)
    }

    @Test
    fun `PersistenceException should contain default message`() {
        val exception = PersistenceException()
        assertEquals("Failed to communicate with the persistence layer", exception.message)
    }

    @Test
    fun `PersistenceException should contain custom message`() {
        val customMessage = "Database connection lost"
        val exception = PersistenceException(customMessage)
        assertEquals(customMessage, exception.message)
    }

    @Test
    fun `PersistenceException should contain cause`() {
        val cause = RuntimeException("Original error")
        val exception = PersistenceException("Database error", cause)
        assertEquals("Database error", exception.message)
        assertEquals(cause, exception.cause)
    }

    /* STORAGE EXCEPTIONS */

    @Test
    fun `StorageException should contain default message`() {
        val exception = StorageException()
        assertEquals("Storage error", exception.message)
    }

    @Test
    fun `StorageException should contain custom message and cause`() {
        val cause = RuntimeException("IO error")
        val exception = StorageException("MinIO error", cause)
        assertEquals("MinIO error", exception.message)
        assertEquals(cause, exception.cause)
    }

    @Test
    fun `StorageNotFoundException should contain default message`() {
        val exception = StorageNotFoundException()
        assertEquals("Object not found on storage", exception.message)
    }

    @Test
    fun `StorageNotFoundException should contain custom message and cause`() {
        val cause = RuntimeException("Bucket not found")
        val exception = StorageNotFoundException("File xyz not found", cause)
        assertEquals("File xyz not found", exception.message)
        assertEquals(cause, exception.cause)
    }

    @Test
    fun `StorageReadException should contain default message`() {
        val exception = StorageReadException()
        assertEquals("Failed to read from storage", exception.message)
    }

    @Test
    fun `StorageReadException should contain custom message and cause`() {
        val cause = RuntimeException("Network timeout")
        val exception = StorageReadException("Read operation failed", cause)
        assertEquals("Read operation failed", exception.message)
        assertEquals(cause, exception.cause)
    }

    @Test
    fun `StorageWriteException should contain default message`() {
        val exception = StorageWriteException()
        assertEquals("Failed to write to storage", exception.message)
    }

    @Test
    fun `StorageWriteException should contain custom message and cause`() {
        val cause = RuntimeException("Disk full")
        val exception = StorageWriteException("Write operation failed", cause)
        assertEquals("Write operation failed", exception.message)
        assertEquals(cause, exception.cause)
    }

    @Test
    fun `StorageCleanupException should contain default message`() {
        val exception = StorageCleanupException()
        assertEquals("Failed to clean up storage resources", exception.message)
    }

    @Test
    fun `StorageCleanupException should contain custom message and cause`() {
        val cause = RuntimeException("Permission denied")
        val exception = StorageCleanupException("Cleanup failed", cause)
        assertEquals("Cleanup failed", exception.message)
        assertEquals(cause, exception.cause)
    }

    /* FILE EXCEPTIONS */

    @Test
    fun `FileNotFoundException should contain default message`() {
        val exception = FileNotFoundException()
        assertEquals("File not found", exception.message)
    }

    @Test
    fun `FileNotFoundException should contain custom message`() {
        val customMessage = "File with ID 123 not found"
        val exception = FileNotFoundException(customMessage)
        assertEquals(customMessage, exception.message)
    }

    @Test
    fun `InvalidFileNameException should contain default message`() {
        val exception = InvalidFileNameException()
        assertEquals("FileName is invalid", exception.message)
    }

    @Test
    fun `InvalidFileNameException should contain custom message`() {
        val customMessage = "Filename contains invalid characters"
        val exception = InvalidFileNameException(customMessage)
        assertEquals(customMessage, exception.message)
    }

    /* FILE SHARE EXCEPTIONS */

    @Test
    fun `UserNotFoundException should contain default message`() {
        val exception = UserNotFoundException()
        assertEquals("User not found", exception.message)
    }

    @Test
    fun `UserNotFoundException should contain custom message`() {
        val customMessage = "User with ID user123 not found"
        val exception = UserNotFoundException(customMessage)
        assertEquals(customMessage, exception.message)
    }

    @Test
    fun `ShareAlreadyExistsException should contain default message`() {
        val exception = ShareAlreadyExistsException()
        assertEquals("Share already exists", exception.message)
    }

    @Test
    fun `ShareAlreadyExistsException should contain custom message`() {
        val customMessage = "Share for user123 already exists"
        val exception = ShareAlreadyExistsException(customMessage)
        assertEquals(customMessage, exception.message)
    }

    @Test
    fun `InvalidUserIdException should contain default message`() {
        val exception = InvalidUserIdException()
        assertEquals("Invalid user ID", exception.message)
    }

    @Test
    fun `InvalidUserIdException should contain custom message`() {
        val customMessage = "User ID format is incorrect"
        val exception = InvalidUserIdException(customMessage)
        assertEquals(customMessage, exception.message)
    }
}
