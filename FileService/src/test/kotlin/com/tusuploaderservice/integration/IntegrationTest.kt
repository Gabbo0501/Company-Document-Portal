package com.tusuploaderservice.integration

import com.tusuploaderservice.FileServiceApplication
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.test.annotation.DirtiesContext
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.transaction.annotation.Transactional
import org.testcontainers.containers.MinIOContainer
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers

@SpringBootTest(classes = [FileServiceApplication::class])
@Testcontainers
@Transactional
@DirtiesContext
abstract class IntegrationTest {

    companion object {
        // --- PostgreSQL Configuration ---
        @Container
        val postgresContainer = PostgreSQLContainer<Nothing>("postgres:latest").apply {
            withDatabaseName("testdb")
            withUsername("testuser")
            withPassword("testpass")
            withReuse(true)
        }

        // --- MinIO Configuration ---
        @Container
        val minioContainer = MinIOContainer("minio/minio:latest").apply {
            withUserName("minio_access_key")
            withPassword("minio_secret_key")
            withExposedPorts(9000)
            withReuse(true)
        }

        @JvmStatic
        @DynamicPropertySource
        fun setProperties(registry: DynamicPropertyRegistry) {

            // Proprietà PostgreSQL
            registry.add("spring.datasource.url", postgresContainer::getJdbcUrl)
            registry.add("spring.datasource.username", postgresContainer::getUsername)
            registry.add("spring.datasource.password", postgresContainer::getPassword)
            registry.add("spring.jpa.hibernate.ddl-auto") { "update" }

            // Proprietà MinIO
            registry.add("minio.url") { minioContainer.getS3URL() }
            registry.add("minio.access-key") { minioContainer.getUserName() }
            registry.add("minio.secret-key") { minioContainer.getPassword() }
            registry.add("minio.bucket") { "test-bucket" }
        }
    }
}