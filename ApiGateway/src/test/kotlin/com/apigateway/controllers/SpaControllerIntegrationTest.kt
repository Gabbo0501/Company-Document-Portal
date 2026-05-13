package com.apigateway.controllers

import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.security.test.context.support.WithMockUser
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.get

@SpringBootTest
@AutoConfigureMockMvc
class SpaControllerIntegrationTest {

    @Autowired
    lateinit var mockMvc: MockMvc

    @Test
    @WithMockUser
    fun `GET slash redirects to ui slash`() {
        mockMvc.get("/").andExpect {
            status { is3xxRedirection() }
            header { string("Location", "/ui/") }
        }
    }

    @Test
    @WithMockUser
    fun `GET index html redirects to ui slash`() {
        mockMvc.get("/index.html").andExpect {
            status { is3xxRedirection() }
        }
    }

    @Test
    @WithMockUser
    fun `GET unknown asset returns 404`() {
        mockMvc.get("/ui/does-not-exist.png").andExpect {
            status { isNotFound() }
        }
    }
}