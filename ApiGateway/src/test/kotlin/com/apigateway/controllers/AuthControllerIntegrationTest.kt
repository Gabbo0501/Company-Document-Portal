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
class AuthControllerIntegrationTest {

    @Autowired
    lateinit var mockMvc: MockMvc

    @Test
    fun `GET userinfo returns 401 when not authenticated`() {
        mockMvc.get("/api/auth/userinfo").andExpect {
            status { isUnauthorized() }
        }
    }

    @Test
    @WithMockUser(username = "alice", roles = ["USER"])
    fun `GET userinfo returns 200 when authenticated with mock user`() {
        mockMvc.get("/api/auth/userinfo").andExpect {
            status { isOk() }
        }
    }
}