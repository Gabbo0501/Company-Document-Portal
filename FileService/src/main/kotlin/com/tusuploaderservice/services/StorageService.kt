package com.tusuploaderservice.services

import com.tusuploaderservice.config.MinIOProperties
import io.minio.ComposeObjectArgs
import io.minio.ComposeSource
import io.minio.GetObjectArgs
import io.minio.MinioClient
import io.minio.PutObjectArgs
import io.minio.RemoveObjectArgs
import org.springframework.stereotype.Service
import java.io.InputStream
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID
import io.minio.ListObjectsArgs
import io.minio.StatObjectArgs
import io.minio.RemoveObjectsArgs
import com.tusuploaderservice.exceptions.StorageWriteException
import com.tusuploaderservice.exceptions.StorageReadException
import com.tusuploaderservice.exceptions.StorageException
import com.tusuploaderservice.exceptions.StorageCleanupException
import com.tusuploaderservice.exceptions.StorageNotFoundException
import com.tusuploaderservice.models.File
import org.slf4j.LoggerFactory
import org.slf4j.Logger

@Service
class StorageService(private val minioClient: MinioClient, private val properties: MinIOProperties) {

    private val logger: Logger = LoggerFactory.getLogger(StorageService::class.java)

    private val yearFmt = DateTimeFormatter.ofPattern("yyyy").withZone(ZoneOffset.UTC)
    private val monthFmt = DateTimeFormatter.ofPattern("MM").withZone(ZoneOffset.UTC)
    private val defaultBucket: String = properties.bucket

    fun partObjectName(uploadId: UUID, index: Int): String = "uploads/$uploadId/parts/$index"

    fun finalObjectName(uploadId: UUID, filename: String, file: File, version: Long): String {
        val sanitized = filename.replace(Regex("[^A-Za-z0-9._-]"), "_")

        return "uploads/${file.id}/v${version}/$sanitized"
    }

    fun putChunkObject(uploadId: UUID, index: Int, input: InputStream, size: Long, contentType: String? = null) {
    logger.debug("\n\t[DEBUG] [storage_service][put_chunk] Starting storage\n\tuploadId={}\n\tpartIndex={}\n\tsize={}\n\tbucket={}", uploadId, index, size, defaultBucket)
        val obj = partObjectName(uploadId, index)
        val args = PutObjectArgs.builder()
            .bucket(defaultBucket)
            .`object`(obj)
            .stream(input, size, -1)
            .contentType(contentType ?: "application/octet-stream")
            .build()

        try {
            minioClient.putObject(args)
            logger.info("\n\t[INFO] [storage_service][put_chunk] Successful storage\n\tobject={}\n\tuploadId={}\n\tpartIndex={}", obj, uploadId, index)
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [storage_service][put_chunk] Failed storage\n\tobject={}\n\tuploadId={}\n\tpartIndex={}\n\tbucket={}", obj, uploadId, index, defaultBucket, e)
            throw StorageWriteException("Failed to put chunk object $obj", e)
        }
    }

    fun putFinalObject(uploadId: UUID, filename: String, input: InputStream, size: Long, contentType: String? = null, file: File?, version: Long): String {
        val obj = finalObjectName(uploadId, filename, file!!, version)
    logger.debug("\n\t[DEBUG] [storage_service][put_final] Starting storage\n\tuploadId={}\n\tfilename={}\n\tsize={}\n\tbucket={}", uploadId, filename, size, defaultBucket)
        val args = PutObjectArgs.builder()
            .bucket(defaultBucket)
            .`object`(obj)
            .stream(input, size, -1)
            .contentType(contentType ?: "application/octet-stream")
            .build()

        try {
            minioClient.putObject(args)
            logger.info("\n\t[INFO] [storage_service][put_final] Successful storage\n\tobject={}\n\tuploadId={}\n\tfilename={}", obj, uploadId, filename)
            return obj
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [storage_service][put_final] Failed storage\n\tobject={}\n\tuploadId={}\n\tfilename={}\n\tbucket={}", obj, uploadId, filename, defaultBucket, e)
            throw StorageWriteException("Failed to put final object $obj", e)
        }
    }

    fun getObject(objectKey: String): InputStream {
        val args = GetObjectArgs.builder()
            .bucket(defaultBucket)
            .`object`(objectKey)
            .build()

    logger.debug("\n\t[DEBUG] [storage_service][get_object] Starting storage\n\tobjectKey={}\n\tbucket={}", objectKey, defaultBucket)
        try {
            val result = minioClient.getObject(args)
            logger.info("\n\t[INFO] [storage_service][get_object] Successful storage\n\tobjectKey={}", objectKey)
            return result
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [storage_service][get_object] Failed storage\n\tobjectKey={}\n\tbucket={}", objectKey, defaultBucket, e)
            throw StorageReadException("Failed to get object $objectKey", e)
        }
    }

    fun deleteObject(objectKey: String) {
        val args = RemoveObjectArgs.builder()
            .bucket(defaultBucket)
            .`object`(objectKey)
            .build()

    logger.debug("\n\t[DEBUG] [storage_service][delete_object] Starting storage\n\tobjectKey={}\n\tbucket={}", objectKey, defaultBucket)
        try {
            minioClient.removeObject(args)
            logger.info("\n\t[INFO] [storage_service][delete_object] Successful storage\n\tobjectKey={}", objectKey)
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [storage_service][delete_object] Failed storage\n\tobjectKey={}\n\tbucket={}", objectKey, defaultBucket, e)
            throw StorageException("Failed to remove object $objectKey", e)
        }
    }

    fun deleteObjects(objectKeys: Collection<String>) {
        objectKeys.forEach { key -> deleteObject(key) }
    }

    fun composeObject(finalObjectKey: String, sourceObjectKeys: List<String>) {
        val sources = sourceObjectKeys.map { key ->
            ComposeSource.builder()
                .bucket(defaultBucket)
                .`object`(key)
                .build()
        }
        val args = ComposeObjectArgs.builder()
            .bucket(defaultBucket)
            .`object`(finalObjectKey)
            .sources(sources)
            .build()

    logger.debug("\n\t[DEBUG] [storage_service][compose_object] Starting storage\n\tfinal={}\n\tpartsCount={}\n\tbucket={}", finalObjectKey, sourceObjectKeys.size, defaultBucket)
        try {
            minioClient.composeObject(args)
            logger.info("\n\t[INFO] [storage_service][compose_object] Successful storage\n\tfinal={}", finalObjectKey)
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [storage_service][compose_object] Failed storage\n\tfinal={}\n\tbucket={}", finalObjectKey, defaultBucket, e)
            throw StorageWriteException("Failed to compose object $finalObjectKey", e)
        }
    }

    fun deleteUploadData(uploadId: UUID) {
        // Define the prefix
        val prefix = "uploads/$uploadId/"

        // Find all the objects (parts and final file, if present) under that prefix
        val listArgs = ListObjectsArgs.builder()
            .bucket(defaultBucket)
            .prefix(prefix)
            .recursive(true)
            .build()

    logger.debug("\n\t[DEBUG] [storage_service][delete_upload_data] Starting storage\n\tuploadId={}\n\tbucket={}", uploadId, defaultBucket)

        val objectsToDelete = minioClient.listObjects(listArgs)
            .map { result -> result.get().objectName() }
            .map { objectName -> io.minio.messages.DeleteObject(objectName) }

        // Delete objects found
        if (objectsToDelete.isNotEmpty()) {
            val removeArgs = RemoveObjectsArgs.builder()
                .bucket(defaultBucket)
                .objects(objectsToDelete)
                .build()

            // minioClient.removeObjects returns an Iterable of undeleted objects
            val errors = minioClient.removeObjects(removeArgs).toList()

            if (errors.isNotEmpty()) {
                logger.error("\n\t[ERROR] [storage_service][delete_upload_data] Failed storage\n\tuploadId={}\n\terrorsCount={}", uploadId, errors.size)
                throw StorageCleanupException("Failed to delete all parts")
            } else {
                logger.info("\n\t[INFO] [storage_service][delete_upload_data] Successful storage\n\tuploadId={}\n\tdeletedCount={}", uploadId, objectsToDelete.size)
            }
        }
    }

    fun statObjectSize(objectKey: String): Long? {
    logger.debug("\n\t[DEBUG] [storage_service][stat_object] Starting storage\n\tobjectKey={}\n\tbucket={}", objectKey, defaultBucket)
        try {
            val args = StatObjectArgs.builder()
                .bucket(defaultBucket)
                .`object`(objectKey)
                .build()

            val stat = minioClient.statObject(args)
            val size = stat.size()
            logger.info("\n\t[INFO] [storage_service][stat_object] Successful storage\n\tobjectKey={}\n\tsize={}", objectKey, size)
            return size
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [storage_service][stat_object] Failed storage\n\tobjectKey={}\n\tmessage={}", objectKey, e.message)
            throw StorageNotFoundException("Object not found on storage: $objectKey")
        }
    }
}
