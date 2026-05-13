package com.tusuploaderservice.services

import com.fasterxml.jackson.databind.ObjectMapper
import com.tusuploaderservice.config.TusProperties
import com.tusuploaderservice.dtos.FileUploadedEventDTO
import com.tusuploaderservice.exceptions.*
import com.tusuploaderservice.models.*
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.repositories.FileVersionRepository
import com.tusuploaderservice.repositories.UploadRepository
import com.tusuploaderservice.repositories.FileShareRepository
import com.tusuploaderservice.repositories.FilesOutboxEventsRepository
import com.tusuploaderservice.security.getCurrentUserDepartment
import com.tusuploaderservice.security.getCurrentUserId
import com.tusuploaderservice.security.getCurrentUserOrganization
import com.tusuploaderservice.security.getCurrentUserRoles
import io.micrometer.tracing.Tracer
import jakarta.transaction.Transactional
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.io.InputStream
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.util.*

@Service
class UploadService(
    private val tusProperties: TusProperties,
    private val uploadRepository: UploadRepository,
    private val fileRepository: FileRepository,
    private val fileVersionRepository: FileVersionRepository,
    private val fileShareRepository: FileShareRepository,
    private val storageService: StorageService,
    private val userDetailServiceClient: UserDetailServiceClient,
    private val outboxRepository: FilesOutboxEventsRepository,
    private val objectMapper: ObjectMapper,
    private val tracer: Tracer,
) {
    private val logger: Logger = LoggerFactory.getLogger(UploadService::class.java)

    @Transactional
    fun createUpload(
        length: Long,
        metadata: String = "",
        fullInputStream: InputStream? = null,
        contentType: String? = null,
        file: File? = null
    ): Upload {

        logger.debug(
            "\n\t[DEBUG] [upload_service][create_upload] Starting upload creation\n\tlength={}\n\tmetadata={}",
            length,
            metadata
        )

        val parsedMetadata = parseMetadata(metadata)

        val filename = parsedMetadata["filename"]
            ?: throw InvalidUploadMetadataException("Missing required 'filename' in Upload-Metadata")

        val currentUserId = getCurrentUserId()

        val currentUserDepartment: String? = getCurrentUserDepartment(userDetailServiceClient)
        val currentUserOrganization: String? = getCurrentUserOrganization(userDetailServiceClient)

        // Create a new Upload object with a unique UUID
        val upload = Upload(
            status = UploadStatus.PENDING,
            metadata = metadata,
            size = length,
            metaFileName = filename,
            ownerId = currentUserId,
            department = currentUserDepartment,
            organization = currentUserOrganization
        )

        var version: Long

        //upload.bucket = minioProperties.bucket
        upload.totalOffset = 0L
        upload.createdAt = Instant.now()
        upload.metaContentType = contentType 
            ?: parsedMetadata["contentType"] 
            ?: parsedMetadata["content-type"] 
            ?: parsedMetadata["filetype"]
            ?: "application/octet-stream"
        //upload.chunkCount = ((length + tusProperties.chunkSize - 1) / tusProperties.chunkSize).toInt()

        // Enforce max size
        if (length > tusProperties.maxSize) {
            logger.error(
                "\n\t[ERROR] [upload_service][create_upload] Upload creation failed\n\tsize={}\n\texceeds max_size={}",
                length,
                tusProperties.maxSize
            )
            throw UploadTooLargeException()
        }

        // Compute expiry from properties
        val ttlDays = tusProperties.uploadTtlDays
        upload.expiresAt = Instant.now().plus(Duration.ofDays(ttlDays))

        //Check if the target file exists and then save the reference to update version later
        if (file != null) {
            upload.targetFile = file;
            version = file.currentVersion?.versionNumber ?: 1
        } else {
            version = 1
        }

        val savedUpload = uploadRepository.save(upload)
        logger.info(
            "\n\t[INFO] [upload_service][create_upload] Upload created\n\tuploadId={}\n\tfilename={}\n\tsize={}\n\tstatus={}",
            savedUpload.id, filename, length, savedUpload.status
        )

        if (fullInputStream != null) {
            logger.debug(
                "\n\t[DEBUG] [upload_service][create_upload] Starting to store final object\n\tuploadId={}\n\tfilename={}\n\tsize={}\n\tcontentType={}",
                savedUpload.id,
                filename,
                length,
                contentType
            )
            try {
                val finalKey = storageService.putFinalObject(
                    savedUpload.id!!,
                    filename,
                    fullInputStream,
                    length,
                    contentType,
                    file!!,
                    version
                )
                savedUpload.tempObjectKey = finalKey
                savedUpload.totalOffset = length
                savedUpload.status = UploadStatus.COMPLETED
                //savedUpload.completedAt = Instant.now()
                uploadRepository.save(savedUpload)
                logger.info(
                    "\n\t[INFO] [upload_service][create_upload] Full upload completed\n\tuploadId={}\n\tfilename={}\n\tsize={}",
                    savedUpload.id, filename, length
                )
            } catch (e: StorageException) {
                savedUpload.status = UploadStatus.FAILED
                uploadRepository.save(savedUpload)
                logger.error(
                    "\n\t[ERROR] [upload_service][create_upload] Failed to store full upload\n\tuploadId={}\n\tfilename={}",
                    savedUpload.id, filename, e
                )
                throw e
            }
        }
        return savedUpload
    }

    // Parse Upload-Metadata header
    fun parseMetadata(header: String): Map<String, String> {

        logger.debug("\n\t[DEBUG] [upload_service][parse_metadata] Starting to parse metadata\n\theader={}", header)

        if (header.isBlank()) return emptyMap()

        val metadata = header.split(",").mapNotNull { entry ->
            val entryTrimmed = entry.trim()

            val separatorIndex = entryTrimmed.indexOf(' ')

            if (separatorIndex > 0 && separatorIndex < entryTrimmed.length - 1) {

                val key = entryTrimmed.substring(0, separatorIndex).trim()
                val base64Value = entryTrimmed.substring(separatorIndex + 1).trim()

                if (key.isNotBlank() && base64Value.isNotBlank()) {
                    val value = try {
                        String(Base64.getDecoder().decode(base64Value))
                    } catch (e: IllegalArgumentException) {
                        logger.warn(
                            "\n\t[WARNING] [upload_service][parse_metadata] Metadata decoding failed\n\t  key={}",
                            key
                        )
                        return@mapNotNull null
                    }
                    key to value
                } else null
            } else null
        }.toMap()
        logger.info("\n\t[INFO] [upload_service][parse_metadata] Completed metadata parsing\n\tmetadata={}", metadata)
        return metadata
    }

    // Return upload by ID
    fun findUploadById(id: String): Upload {
        try {
            logger.debug("\n\t[DEBUG] [upload_service][find_upload] Starting to find upload by ID\n\tuploadId={}", id)
            val u = uploadRepository.findById(UUID.fromString(id)).orElse(null)
            if (u == null) throw UploadNotFoundException("Upload $id not found")

            val currentUserId = getCurrentUserId()
            val isAdmin = getCurrentUserRoles().any { it.equals("admin", ignoreCase = true) }

            if (u.ownerId != currentUserId && !isAdmin) {
                throw AccessDeniedException("Access denied: You are not the owner of this upload session.")
            }
            logger.info("\n\t[INFO] [upload_service][find_upload] Upload found\n\tuploadId={}", id)
            return u
        } catch (e: UploadNotFoundException) {
            logger.warn("\n\t[WARNING] [upload_service][find_upload] Upload not found\n\tuploadId={}", id)
            throw e
        } catch (e: Exception) {
            logger.error(
                "\n\t[ERROR] [upload_service][find_upload] Failed to retrieve upload by ID\n\tuploadId={}",
                id,
                e
            )
            throw PersistenceException("Failed to retrieve upload by ID", e)
        } catch (e: AccessDeniedException) {
            throw e
        }
    }

    // Return all uploads
    fun findAllUploads(): List<Upload> {
        try {
            logger.debug("\n\t[DEBUG] [upload_service][find_all] Starting to find all uploads")
            val uploads = uploadRepository.findAll()//.filter { !it.eliminated }
            logger.info("\n\t[INFO] [upload_service][find_all] Found uploads \n\tids: {}", uploads.map { it.id })
            return uploads
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [upload_service][find_all] Failed to retrieve uploads", e)
            throw PersistenceException("Failed to retrieve uploads", e)
        }
    }

    //append chunk
    @Transactional
    fun appendChunk(
        id: String, clientOffset: Long, bytes: ByteArray, checksumHeader: String? = null
    ): Long {

        try {
            logger.debug(
                "\n\t[DEBUG] [upload_service][append_chunk] Starting to append chunk\n\tuploadId={}\n\tclientOffset={}\n\tchunkSize={}",
                id,
                clientOffset,
                bytes.size
            )

            val uuid = UUID.fromString(id)
            val upload = uploadRepository.findById(uuid).orElse(null)

            val currentUserId = getCurrentUserId()
            val isAdmin = getCurrentUserRoles().any { it.equals("admin", ignoreCase = true) }

            if (upload == null) throw UploadNotFoundException("Upload $id not found")

            if (upload.ownerId != currentUserId && !isAdmin) {
                throw AccessDeniedException("Access denied: You cannot modify this upload session.")
            }

            // TUS validations (Offset, Length, Checksum)
            if (upload.totalOffset != clientOffset) {
                logger.warn(
                    "\n\t[WARNING] [upload_service][append_chunk] Invalid offset received\n\tuploadId={}\n\texpected={}\n\treceived={}",
                    id,
                    upload.totalOffset,
                    clientOffset
                )
                throw InvalidUploadOffset("Invalid Offset")
            }
            if (upload.totalOffset + bytes.size > upload.size) {
                logger.warn(
                    "\n\t[WARNING] [upload_service][append_chunk] Chunk exceeds declared upload length\n\tuploadId='{}'\n\toffset='{}'\n\tchunkSize='{}'\n\tuploadSize='{}'",
                    id, clientOffset, bytes.size, upload.size
                )
                throw UploadTooLargeException("Chunk exceeds declared Upload-Length")
            }
            checksumHeader?.let { header ->
                val parts = header.split(" ")
                if (parts.size == 2) {
                    val algorithm = parts[0].lowercase()
                    val expectedHash = Base64.getDecoder().decode(parts[1])
                    val actualHash = MessageDigest.getInstance(algorithm).digest(bytes)
                    if (!actualHash.contentEquals(expectedHash)) {
                        throw UploadChecksumMismatchException("Checksum does not match")
                    }
                }
            }

            val partIndex = (clientOffset / tusProperties.chunkSize).toInt() + 1
            try {
                storageService.putChunkObject(
                    upload.id!!,
                    partIndex,
                    bytes.inputStream(),
                    bytes.size.toLong()
                )
            } catch (e: StorageWriteException) {
                logger.error(
                    "\n\t[ERROR] [upload_service][append_chunk] Storage write failed\n\tuploadId={}\n\toffset_start={}",
                    id,
                    clientOffset,
                    e
                )

                upload.status = UploadStatus.FAILED

                uploadRepository.save(upload)
                logger.error(
                    "\n\t[ERROR] [upload_service][append_chunk] Storage write failed\n\tuploadId={}\n\toffset={}\n\tpartIndex={}",
                    id,
                    clientOffset,
                    partIndex,
                    e
                )
                throw e
            }

            // Update db offset
            upload.totalOffset += bytes.size

            if (upload.totalOffset == upload.size) {
                //upload.status = UploadStatus.COMPLETED
                upload.mergeMode = MergeMode.SERVER_SIDE

                val filenameFromEntity = upload.metaFileName


                val totalParts = ((upload.size + tusProperties.chunkSize - 1) / tusProperties.chunkSize).toInt()

                val sourceObjectKeys = (1..totalParts).map { index ->
                    storageService.partObjectName(upload.id!!, index)
                }

                logger.info("here: part: $sourceObjectKeys")

                // Validate part sizes before composing final object
                val partSizes = sourceObjectKeys.map { key ->
                    val size = storageService.statObjectSize(key)
                    logger.debug("[upload_service] part size for {} = {}", key, size)
                    size ?: 0L
                }

                val oversized = partSizes.any { it > tusProperties.chunkSize }
                if (oversized) {
                    logger.error(
                        "[upload_service] One or more parts exceed configured chunkSize: {} > {}",
                        partSizes,
                        tusProperties.chunkSize
                    )
                    throw StorageWriteException("One or more parts exceed configured chunkSize; cannot compose final object")
                }

                //upload.completedAt = Instant.now()

                //file.id=upload.id

                if (upload.targetFile == null) {
                    var file = File(
                        createdAt = upload.createdAt,
                        latestChecksum = upload.metaChecksum,
                        latestContentType = upload.metaContentType,
                        latestFilename = upload.metaFileName,
                        latestSize = upload.size,
                        ownerId = upload.ownerId ?: "",
                        department = upload.department,
                        organization = upload.organization
                    )
                    file = fileRepository.save(file)
                    val fileVersion = createVersion(file, upload, 1, sourceObjectKeys)

                    file.currentVersion = fileVersion
                    upload.targetFile = file
                    file.versions.add(fileVersion)
                    file.latestChecksum = fileVersion.checksum
                    file = fileRepository.save(file)

                    publishUploadEvent(file, fileVersion)

                } else {
                    var file = fileRepository.findById(upload.targetFile!!.id!!).get()
                    var fileVersion = fileVersionRepository.findById(file.currentVersion!!.id!!).get()

                    fileVersion = createVersion(file, upload, fileVersion.versionNumber + 1, sourceObjectKeys)
                    file.currentVersion = fileVersion
                    file.versions.add(fileVersion)
                    file.latestChecksum = fileVersion.checksum
                    file.latestSize = fileVersion.size
                    file.latestFilename = fileVersion.filename
                    file.latestContentType = fileVersion.contentType
                    file = fileRepository.save(file)

                    publishUploadEvent(file, fileVersion)
                }

                uploadRepository.delete(upload)
                return upload.totalOffset
            } else {
                if (upload.status == UploadStatus.PENDING) {
                    upload.status = UploadStatus.UPLOADING
                }
                logger.info(
                    "\n\t[INFO] [upload_service][append_chunk] Chunk accepted\n\tuploadId={}\n\tnew_offset={}",
                    id,
                    upload.totalOffset
                )
            }

            uploadRepository.save(upload)
            return upload.totalOffset

        } catch (e: UploadNotFoundException) {
            logger.warn("\n\t[WARNING] [upload_service][append_chunk] Upload not found\n\tuploadId={}", id)
            throw e
        } catch (e: UploadChecksumMismatchException) {
            logger.warn("\n\t[WARNING] [upload_service][append_chunk] Checksum mismatch\n\tuploadId={}", id)
            throw e
        } catch (e: StorageException) {
            logger.error("\n\t[ERROR] [upload_service][append_chunk] Storage exception\n\tuploadId={}", id, e)
            throw e
        } catch (e: InvalidUploadOffset) {
            logger.error("\n\t[ERROR] [upload_service][append_chunk] Upload offset mismatch\n\tuploadId={}", id, e)
            throw e
        } catch (e: UploadChecksumMismatchException) {
            throw e
        } catch (e: UploadTooLargeException) {
            logger.error(
                "\n\t[ERROR] [upload_service][append_chunk] Upload offset larger than upload length\n\tuploadId={}",
                id,
                e
            )
            throw e
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [upload_service][append_chunk] Failed to append chunk\n\tuploadId={}", id, e)
            throw PersistenceException("Failed to append chunk to upload", e)
        } catch (e: AccessDeniedException) {
            throw e
        }
    }

    fun createVersion(file: File, upload: Upload, version: Long, sourceObjectKeys: List<String>): FileVersion {
        //val objectKey = "uploads/${file.id}/v${version}/${upload.metaFileName}"
        val objectKey = storageService.finalObjectName(upload.id!!, upload.metaFileName!!, file, version)

        logger.debug(
            "\n\t[DEBUG] [upload_service][compose] Composing final object\n\tuploadId={}\n\tfinalKey={}\n\tparts={}",
            upload.id,
            objectKey,
            sourceObjectKeys.size
        )
        storageService.composeObject(objectKey, sourceObjectKeys)
        storageService.deleteObjects(sourceObjectKeys)

        logger.info(
            "\n\t[INFO] [complete] Upload completed\n\tid={}\n\tsize={}\n\tobjectKey={}\n\tchecksum={}",
            upload.id,
            upload.size,
            objectKey,
            upload.metaChecksum
        )

        // Compute final checksum
        val digest = MessageDigest.getInstance("sha256")
        storageService.getObject(objectKey).use { input ->
            val buffer = ByteArray(8192)
            var bytesRead: Int
            while (input.read(buffer).also { bytesRead = it } != -1) {
                digest.update(buffer, 0, bytesRead)
            }
        }
        val checksumBytes = digest.digest()
        upload.metaChecksum = Base64.getEncoder().encodeToString(checksumBytes)

        val fileVersion = FileVersion(
            file = file,
            versionNumber = version,
            size = upload.size,
            checksum = upload.metaChecksum!!,
            contentType = upload.metaContentType!!,
            filename = upload.metaFileName!!,
            objectKey = objectKey,
            createdAt = Instant.now()
        )

        return fileVersionRepository.save(fileVersion)
    }

    @Transactional
    fun deleteUpload(id: String) {
        try {
            logger.debug(
                "\n\t[DEBUG] [upload_service][delete_upload] Starting hard-deletion process\n\tuploadId={}",
                id
            )
            val uuid = UUID.fromString(id)
            val upload = uploadRepository.findById(uuid).orElseThrow { UploadNotFoundException("Upload $id not found") }

            val currentUserId = getCurrentUserId()
            val isAdmin = getCurrentUserRoles().any { it.equals("admin", ignoreCase = true) }

            if (upload.ownerId != currentUserId && !isAdmin) {
                throw AccessDeniedException("Access denied: You cannot delete this upload session.")
            }

            // Delete binary data from minio
            storageService.deleteUploadData(uuid)
            // Delete metadata from db
            uploadRepository.delete(upload)
            logger.info(
                "\n\t[INFO] [upload_service][delete_upload] Upload successfully hard-deleted\n\tuploadId={}",
                id
            )

        } catch (e: UploadNotFoundException) {
            logger.warn("\n\t[WARNING] [upload_service][delete_upload] Upload not found\n\tuploadId={}", id)
            throw e
        } catch (e: StorageException) {
            logger.error("\n\t[ERROR] [upload_service][delete_upload] Storage cleanup failed\n\tuploadId={}", id, e)
            throw e
        } catch (e: Exception) {
            logger.error(
                "\n\t[ERROR] [upload_service][delete_upload] Failed to hard-delete upload\n\tuploadId={}",
                id,
                e
            )
            throw PersistenceException("Failed to hard-delete upload", e)
        } catch (e: AccessDeniedException) {
            throw e
        }
    }

    @Transactional
    fun createUploadWithValidation(
        length: Long?,
        metadataHeader: String,
        tusVersion: String?,
        fileId: String?
    ): Upload {
        logger.debug(
            "\n\t[DEBUG] [upload_service][create_upload] Starting upload creation with validation\n\tlength={}\n\tmetadataHeader={}\n\ttusVersion={}",
            length,
            metadataHeader,
            tusVersion
        )
        val tusVersionsList = tusVersion?.split(",")?.map { it.trim() } ?: emptyList()
        if (fileId != null) {
            val file = fileRepository.findById(UUID.fromString(fileId))
            if (!file.isPresent) {
                throw FileNotFoundException("File not found with id: $fileId")
            }
            
            // Check authorization for version upload
            val currentUserId = getCurrentUserId()
            val currentRoles = getCurrentUserRoles()
            val isAdmin = currentRoles.any { it.equals("admin", ignoreCase = true) }
            val isManager = currentRoles.any { it.equals("manager", ignoreCase = true) }
            val targetFile = file.get()
            
            val canUploadVersion = if (isAdmin) {
                true
            } else if (targetFile.ownerId == currentUserId) {
                true
            } else if (isManager && !targetFile.department.isNullOrBlank()) {
                val currentUserDept = try { getCurrentUserDepartment(userDetailServiceClient) } catch (_: Exception) { null }
                val currentUserOrganization = try { getCurrentUserOrganization(userDetailServiceClient) } catch (_: Exception) { null }
                currentUserDept == targetFile.department && currentUserOrganization == resolveFileOrganization(targetFile)
            } else {
                // Check if user has WRITE share permission
                try {
                    val share = fileShareRepository.findByFileIdAndSharedWith(targetFile.id!!, currentUserId)
                    share != null && share.permission == Permission.WRITE
                } catch (_: Exception) {
                    false
                }
            }
            
            if (!canUploadVersion) {
                logger.warn("\n\t[WARNING] [upload_service][create_upload] Access denied for version upload\n\tfileId={}\n\tcurrentUserId={}", fileId, currentUserId)
                throw AccessDeniedException("Access denied: You cannot upload a new version of this file")
            }
            
            if (tusVersionsList.isEmpty() || tusVersionsList.none { tusProperties.supportedVersions.contains(it) }) throw TusVersionNotSupportedException()
            val parsedLength = length ?: throw UploadLengthMissingException()
            return createUpload(parsedLength, metadataHeader, file = targetFile)
        }
        if (tusVersionsList.isEmpty() || tusVersionsList.none { tusProperties.supportedVersions.contains(it) }) throw TusVersionNotSupportedException()
        val parsedLength = length ?: throw UploadLengthMissingException()
        return createUpload(parsedLength, metadataHeader)
    }

    private fun publishUploadEvent(file: File, fileVersion: FileVersion) {
        try {
            logger.debug("\n\t[DEBUG] [upload_service] Saving outbox event for fileId={}", file.id)

            val ownerId = UUID.fromString(file.ownerId)
            val ownerUsername = userDetailServiceClient.getUserById(ownerId)?.fullName
            val currentTraceId = tracer.currentSpan()?.context()?.traceId()

            val eventPayload = FileUploadedEventDTO(
                fileVersionId = fileVersion.id!!,
                fileId = file.id!!,
                ownerUserId = ownerId,
                ownerUsername = ownerUsername,
                ownerDepartment = file.department,
                filename = fileVersion.filename,
                contentType = fileVersion.contentType,
                traceId = currentTraceId,
            )

            val jsonPayload = objectMapper.writeValueAsString(eventPayload)
            val outboxEntry = FilesOutboxEvents(
                aggregateId = file.id.toString(),
                aggregateType = "File",
                type = "FILE_UPLOADED",
                payload = jsonPayload
            )

            outboxRepository.save(outboxEntry)

            logger.info("\n\t[INFO] [upload_service] Outbox record saved successfully for fileVersionId={}", fileVersion.id)
        } catch(e: Exception) {
            logger.error("\n\t[ERROR] [upload_service] Failed to save outbox record for fileId={}", file.id, e)
            throw PersistenceException("Could not save outbox event", e)
        }
    }

    private fun resolveFileOrganization(file: File): String? {
        file.organization?.let { return it }
        val ownerId = runCatching { UUID.fromString(file.ownerId) }.getOrNull() ?: return null
        return userDetailServiceClient.getUserById(ownerId)?.organization
    }
}
