package com.tusuploaderservice.config

import io.minio.BucketExistsArgs
import io.minio.MakeBucketArgs
import io.minio.MinioClient
import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class MinioBucketInitializer(private val minioClient: MinioClient, private val properties: MinIOProperties) {

    private val log = LoggerFactory.getLogger(javaClass)

    @Bean
    fun bucketCreation(): ApplicationRunner = ApplicationRunner {
        val bucket = properties.bucket

        try {
            val exists = minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())
            if(!exists) {
                log.info("Bucket '$bucket' does not exist: creating...")
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build())
                log.info("Bucket '$bucket' created.")
            } else {
                log.info("Bucket '$bucket' already exist.")
            }
        } catch(e: Exception) {
            log.error("Error in checking/creating bucket '$bucket'", e)
            throw e
        }
    }
}

