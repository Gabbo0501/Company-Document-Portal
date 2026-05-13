package com.tusuploaderservice.integration

import com.tusuploaderservice.config.MinIOProperties
import com.tusuploaderservice.config.TestJwtConfig
import io.minio.GetObjectArgs
import io.minio.MinioClient
import io.minio.PutObjectArgs
import io.minio.RemoveObjectArgs
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import org.springframework.security.test.context.support.WithMockUser
import java.io.ByteArrayInputStream
import java.nio.charset.StandardCharsets

@SpringBootTest
@Import(TestJwtConfig::class)
@WithMockUser(roles = ["admin", "manager", "staff"])
class StorageServiceIntegrationTest @Autowired constructor(
    private val minioClient: MinioClient,
    private val minioProperties: MinIOProperties
) : IntegrationTest() {

    private val testBucket by lazy { minioProperties.bucket }
    private val testContent = "Storage test content."

    private fun uploadTestObject(key: String, content: String) {
        val data = content.toByteArray(StandardCharsets.UTF_8)
        minioClient.putObject(
            PutObjectArgs.builder()
                .bucket(testBucket)
                .`object`(key)
                .stream(ByteArrayInputStream(data), data.size.toLong(), -1)
                .contentType("text/plain")
                .build()
        )
    }

    private fun downloadTestObject(key: String): ByteArray {
        return minioClient.getObject(
            GetObjectArgs.builder()
                .bucket(testBucket)
                .`object`(key)
                .build()
        ).readAllBytes()
    }

    @Test
    fun `should upload and retrieve data successfully`() {
        val objectName = "test-upload-${System.currentTimeMillis()}.txt"

        uploadTestObject(objectName, testContent)

        val downloadedContent = downloadTestObject(objectName).toString(StandardCharsets.UTF_8)

        assertEquals(testContent, downloadedContent, "Il contenuto scaricato deve corrispondere.")
    }

    @Test
    fun `should delete object successfully and object should be removed`() {
        val objectName = "test-delete-${System.currentTimeMillis()}.tmp"

        uploadTestObject(objectName, "to_be_deleted")

        minioClient.removeObject(
            RemoveObjectArgs.builder()
                .bucket(testBucket)
                .`object`(objectName)
                .build()
        )

        assertThrows<io.minio.errors.ErrorResponseException> {
            downloadTestObject(objectName)
        }
    }
}