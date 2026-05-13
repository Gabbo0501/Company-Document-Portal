package com.userdetailservice.m2m

import com.userdetailservice.models.Role
import com.userdetailservice.models.User
import com.userdetailservice.repositories.UserRepository
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.http.MediaType
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import java.util.UUID

@SpringBootTest
@AutoConfigureMockMvc
class Machine2MachineTest @Autowired constructor(
    private val mockMvc: MockMvc,
    private val userRepository: UserRepository
) {

    private lateinit var existingUserId: UUID

    @BeforeEach
    fun setUp() {
        userRepository.deleteAll()

        val savedUser = userRepository.save(
            User(
                fullName = "Test User",
                email = "test.user@example.com",
                role = Role.STAFF,
                deleted = false
            )
        )

        existingUserId = savedUser.id
            ?: error("Saved user ID is null; ensure the User entity defines an @Id and it is generated/populated")
    }

    @Test
    fun `UserDetailService rejects calls without any token (401)`() {
        mockMvc.perform(
            get("/api/users/me")
                .accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isUnauthorized)
    }

    @Test
    fun `UserDetailService accepts calls only with a valid token (200 on authenticated endpoint)`() {
        mockMvc.perform(
            get("/api/users/me")
                .with(
                    jwt()
                        .jwt { it.subject(existingUserId.toString()) }
                        .authorities(SimpleGrantedAuthority("ROLE_anything"))
                )
                .accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isOk)
    }

    @Test
    fun `UserDetailService allows privileged endpoint with required role (200)`() {
        mockMvc.perform(
            get("/api/users")
                .with(
                    jwt()
                        .jwt { it.subject(existingUserId.toString()) }
                        .authorities(SimpleGrantedAuthority("ROLE_ADMIN"))
                )
                .accept(MediaType.APPLICATION_JSON)
        ).andExpect(status().isOk)
    }
}