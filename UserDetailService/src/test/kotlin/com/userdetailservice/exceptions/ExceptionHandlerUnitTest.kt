package com.userdetailservice.exceptions

import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.validation.BindingResult
import org.springframework.validation.FieldError
import org.springframework.web.bind.MethodArgumentNotValidException
import java.util.UUID

class ExceptionHandlerUnitTest {

    private lateinit var exceptionHandler: GlobalExceptionHandler

    @BeforeEach
    fun setup() {
        exceptionHandler = GlobalExceptionHandler()
    }

    @Test
    fun `handleUserNotFound should return 404 with error response`() {
        // Given
        val userId = UUID.randomUUID()
        val exception = UserNotFoundException(userId)

        // When
        val response = exceptionHandler.handleUserNotFound(exception)

        // Then
        assertEquals(HttpStatus.NOT_FOUND, response.statusCode)
        assertNotNull(response.body)
        assertEquals(404, response.body?.status)
        assertEquals("Not Found", response.body?.error)
        assertEquals("User with id $userId not found", response.body?.message)
        assertNotNull(response.body?.timestamp)
    }

    @Test
    fun `handleUserAlreadyExists should return 409 with error response`() {
        // Given
        val userId = UUID.randomUUID()
        val exception = UserAlreadyExistsException(userId)

        // When
        val response = exceptionHandler.handleUserAlreadyExists(exception)

        // Then
        assertEquals(HttpStatus.CONFLICT, response.statusCode)
        assertNotNull(response.body)
        assertEquals(409, response.body?.status)
        assertEquals("Conflict", response.body?.error)
        assertEquals("User with id $userId already exists", response.body?.message)
        assertNotNull(response.body?.timestamp)
    }

    @Test
    fun `handleBadRequest should return 400 with error response`() {
        // Given
        val customMessage = "Invalid input data"
        val exception = BadRequestException(customMessage)

        // When
        val response = exceptionHandler.handleBadRequest(exception)

        // Then
        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
        assertNotNull(response.body)
        assertEquals(400, response.body?.status)
        assertEquals("Bad Request", response.body?.error)
        assertEquals(customMessage, response.body?.message)
        assertNotNull(response.body?.timestamp)
    }

    @Test
    fun `handleJsonParsingError should return 400 with malformed JSON message`() {
        // Given
        val exception = mockk<HttpMessageNotReadableException>()

        // When
        val response = exceptionHandler.handleJsonParsingError(exception)

        // Then
        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
        assertNotNull(response.body)
        assertEquals(400, response.body?.status)
        assertEquals("Bad Request", response.body?.error)
        assertEquals("Malformed JSON or invalid value", response.body?.message)
        assertNotNull(response.body?.timestamp)
    }

    @Test
    fun `handleValidationErrors should return 400 with field errors message`() {
        // Given
        val bindingResult = mockk<BindingResult>()
        val fieldError1 = FieldError("user", "email", "must be a valid email")
        val fieldError2 = FieldError("user", "fullName", "must not be blank")
        
        every { bindingResult.fieldErrors } returns listOf(fieldError1, fieldError2)
        
        val exception = mockk<MethodArgumentNotValidException>()
        every { exception.bindingResult } returns bindingResult

        // When
        val response = exceptionHandler.handleValidationErrors(exception)

        // Then
        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
        assertNotNull(response.body)
        val expected = "email: must be a valid email; fullName: must not be blank"
        assertEquals(expected, response.body?.message)
    }

    @Test
    fun `handleValidationErrors should handle empty field errors`() {
        // Given
        val bindingResult = mockk<BindingResult>()
        every { bindingResult.fieldErrors } returns emptyList()
        
        val exception = mockk<MethodArgumentNotValidException>()
        every { exception.bindingResult } returns bindingResult

        // When
        val response = exceptionHandler.handleValidationErrors(exception)

        // Then
        assertEquals(HttpStatus.BAD_REQUEST, response.statusCode)
        assertNotNull(response.body)
        assertEquals("Validation failed", response.body?.message)
    }

    @Test
    fun `ErrorResponse should be created with all fields`() {
        // Given
        val status = 404
        val error = "Not Found"
        val message = "Resource not found"

        // When
        val errorResponse = ErrorResponse(
            status = status,
            error = error,
            message = message
        )

        // Then
        assertEquals(status, errorResponse.status)
        assertEquals(error, errorResponse.error)
        assertEquals(message, errorResponse.message)
        assertNotNull(errorResponse.timestamp)
    }
}
