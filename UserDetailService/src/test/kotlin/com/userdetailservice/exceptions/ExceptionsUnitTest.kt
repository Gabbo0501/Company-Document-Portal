package com.userdetailservice.exceptions

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import java.util.UUID

class ExceptionsUnitTest {

    @Test
    fun `UserNotFoundException should contain userId in message`() {
        // Given
        val userId = UUID.randomUUID()

        // When
        val exception = UserNotFoundException(userId)

        // Then
        assertNotNull(exception.message)
        assertEquals("User with id $userId not found", exception.message)
    }

    @Test
    fun `UserAlreadyExistsException should contain userId in message`() {
        // Given
        val userId = UUID.randomUUID()

        // When
        val exception = UserAlreadyExistsException(userId)

        // Then
        assertNotNull(exception.message)
        assertEquals("User with id $userId already exists", exception.message)
    }

    @Test
    fun `UserAlreadyExistsException should handle null userId`() {
        // When
        val exception = UserAlreadyExistsException(null)

        // Then
        assertNotNull(exception.message)
        assertEquals("User with id null already exists", exception.message)
    }

    @Test
    fun `BadRequestException should contain custom message`() {
        // Given
        val customMessage = "Invalid input data"

        // When
        val exception = BadRequestException(customMessage)

        // Then
        assertNotNull(exception.message)
        assertEquals(customMessage, exception.message)
    }

    @Test
    fun `ErrorResponse should have correct default timestamp`() {
        // When
        val errorResponse = ErrorResponse(
            status = 404,
            error = "Not Found",
            message = "Resource not found"
        )

        // Then
        assertNotNull(errorResponse.timestamp)
        assertEquals(404, errorResponse.status)
        assertEquals("Not Found", errorResponse.error)
        assertEquals("Resource not found", errorResponse.message)
    }
}
