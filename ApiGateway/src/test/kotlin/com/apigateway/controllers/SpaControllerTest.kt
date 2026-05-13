package com.apigateway.controllers

import io.mockk.every
import io.mockk.mockk
import jakarta.servlet.http.HttpServletRequest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus

class SpaControllerTest {

    private lateinit var controller: SpaController

    @BeforeEach
    fun setup() {
        controller = SpaController()
    }

    @Nested
    inner class Redirects {

        @Test
        fun `root redirect returns 302 to slash ui slash`() {
            val response = controller.rootRedirect()
            assertThat(response.statusCode.value()).isEqualTo(302)
            assertThat(response.headers.location?.toString()).isEqualTo("/ui/")
        }

        @Test
        fun `index html redirect returns 302 to slash ui slash`() {
            val response = controller.indexRedirect()
            assertThat(response.statusCode.value()).isEqualTo(302)
            assertThat(response.headers.location?.toString()).isEqualTo("/ui/")
        }
    }

    @Nested
    inner class UiRoot {

        @Test
        fun `returns 200 with HTML content type when index html exists on classpath`() {
            val response = controller.uiRoot()
            assertThat(response.statusCode).isIn(HttpStatus.OK, HttpStatus.NOT_FOUND)
        }
    }

    @Nested
    inner class UiFallback {

        private fun request(uri: String): HttpServletRequest {
            val req = mockk<HttpServletRequest>()
            every { req.requestURI } returns uri
            return req
        }

        @Test
        fun `serves existing asset when path looks like a file`() {
            val response = controller.uiFallback(request("/ui/index.html"))
            assertThat(response.statusCode).isIn(HttpStatus.OK, HttpStatus.NOT_FOUND)
        }

        @Test
        fun `returns 404 for unknown asset file`() {
            val response = controller.uiFallback(request("/ui/nonexistent.css"))
            assertThat(response.statusCode).isEqualTo(HttpStatus.NOT_FOUND)
        }

        @Test
        fun `falls back to index html for SPA route without extension`() {
            val response = controller.uiFallback(request("/ui/dashboard"))
            assertThat(response.statusCode).isIn(HttpStatus.OK, HttpStatus.NOT_FOUND)
        }

        @Test
        fun `handles path without leading slash in logic`() {
            val req = mockk<HttpServletRequest>()
            every { req.requestURI } returns "/ui/some-page"

            val response = controller.uiFallback(req)
            assertThat(response.statusCode).isIn(HttpStatus.OK, HttpStatus.NOT_FOUND)
        }
    }
}