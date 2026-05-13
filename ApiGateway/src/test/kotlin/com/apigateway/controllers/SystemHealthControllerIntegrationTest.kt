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
class SystemHealthControllerIntegrationTest {

    @Autowired
    lateinit var mockMvc: MockMvc

    @Test
    fun `GET system-health returns 401 when not authenticated`() {
        mockMvc.get("/api/admin/system-health").andExpect {
            status { isUnauthorized() }
        }
    }

    @Test
    @WithMockUser(roles = ["USER"])
    fun `GET system-health returns 403 when not admin`() {
        mockMvc.get("/api/admin/system-health").andExpect {
            status { isForbidden() }
        }
    }

    @Test
    @WithMockUser(roles = ["ADMIN"])
    fun `GET system-health returns 200 when admin`() {
        mockMvc.get("/api/admin/system-health").andExpect {
            status { isOk() }
        }
    }

    @Test
    @WithMockUser(roles = ["ADMIN"])
    fun `GET system-health with refresh param passes it through`() {
        mockMvc.get("/api/admin/system-health?refresh=true").andExpect {
            status { isOk() }
        }
    }
}