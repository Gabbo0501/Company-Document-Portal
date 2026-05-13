package com.userdetailservice.config

import com.userdetailservice.models.Role
import com.userdetailservice.models.User
import com.userdetailservice.repositories.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.boot.CommandLineRunner
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Component
class SeedDatabase(private val userRepository: UserRepository) : CommandLineRunner {

    private val logger = LoggerFactory.getLogger(SeedDatabase::class.java)

    @Transactional
    override fun run(vararg args: String?) {
        logger.info("[seed] Checking initial users")

        val initialUsers = listOf(
            User(
                id = UUID.fromString("29af6c47-dd25-4bf8-bd7f-0afd5722f4ca"),
                fullName = "Admin Admin",
                email = "admin@wa2.com",
                username = "admin",
                role = Role.ADMIN,
                organization = "PoliTO",
                department = "Administration",
                storageQuota = 1_000_000_000L,
                notes = "Seeded admin user"
            ),
            User(
                id = UUID.fromString("88c79270-54f1-4369-9499-e2f11bfe20c0"),
                fullName = "Manager Manager",
                email = "manager@wa2.com",
                username = "manager",
                role = Role.MANAGER,
                organization = "PoliTO",
                department = "Sales",
                storageQuota = 500_000_000L,
                notes = "Seeded manager user"
            ),
            User(
                id = UUID.fromString("c6f6fa9d-05a0-40c6-b86b-54da7d7896be"),
                fullName = "Staff Staff",
                email = "staff@wa2.com",
                username = "staff",
                role = Role.STAFF,
                organization = "PoliTO",
                department = "Sales",
                storageQuota = 100_000_000L,
                notes = "Seeded staff user"
            )
        )

        for(u in initialUsers) {
            try {
                val exists = u.id?.let { userRepository.findById(it).isPresent } ?: false
                if (exists) {
                    logger.info("[seed] User already exists (id={}) - skipping: {}", u.id, u.email)
                    continue
                }

                val byEmail = userRepository.findByFullNameOrEmail(u.fullName, u.email)
                if(byEmail.isNotEmpty()) {
                    logger.info("[seed] User already exists by email/fullName - skipping: {}", u.email)
                    continue
                }

                userRepository.save(u)
                logger.info("[seed] Created user id={} email={}", u.id, u.email)
            } catch (ex: Exception) {
                logger.error("[seed] Failed to create user {}: {}", u.email, ex.message)
            }
        }

        logger.info("[seed] Initial user check complete")
    }
}
