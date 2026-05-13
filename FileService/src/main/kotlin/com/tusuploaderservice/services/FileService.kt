package com.tusuploaderservice.services

import com.fasterxml.jackson.databind.ObjectMapper
import com.tusuploaderservice.dtos.*
import com.tusuploaderservice.exceptions.*
import com.tusuploaderservice.models.AiProcessingStatus
import com.tusuploaderservice.models.File
import com.tusuploaderservice.models.FilesOutboxEvents
import com.tusuploaderservice.models.Permission
import com.tusuploaderservice.repositories.FileRepository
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
import org.springframework.core.io.InputStreamResource
import org.springframework.http.MediaType
import org.springframework.stereotype.Service
import java.time.Instant
import java.util.*

@Service
class FileService(
    private val storageService: StorageService,
    private val fileRepository: FileRepository,
    private val userDetailServiceClient: UserDetailServiceClient,
    private val fileShareRepository: FileShareRepository,
    private val outboxRepository: FilesOutboxEventsRepository,
    private val objectMapper: ObjectMapper,
    private val aiProcessingServiceClient: AIProcessingServiceClient,
    private val tracer: Tracer
) {
    private val logger: Logger = LoggerFactory.getLogger(javaClass)

    private fun getMyFilesRaw(): List<File> {
        val currentUserId = getCurrentUserId()
        return fileRepository.findAll().filter { !it.deleted && it.ownerId == currentUserId }
    }

    private fun getAllFilesRaw(): List<File> {
        return fileRepository.findAll().filter { !it.deleted }
    }

    private fun getDepartmentFilesRaw(): List<File> {
        val currentDept = getCurrentUserDepartment(userDetailServiceClient)
        val currentOrganization = getCurrentUserOrganization(userDetailServiceClient)
        if (currentDept.isNullOrBlank() || currentOrganization.isNullOrBlank()) {
            return emptyList()
        }
        return fileRepository.findAll().filter { !it.deleted && isSameDepartmentAndOrganization(it, currentDept, currentOrganization) }
    }

    private fun getSharedFilesRaw(): List<File> {
        val currentUserId = getCurrentUserId()
        val shares = fileShareRepository.findBySharedWith(currentUserId)
        val sharedFileIds = shares.mapNotNull { it.file?.id }.toSet()
        if (sharedFileIds.isEmpty()) {
            return emptyList()
        }
        return fileRepository.findAll().filter { !it.deleted && it.id in sharedFileIds }
    }

    private fun applyFiltersAndPaginate(files: List<File>, params: FileQuery): PaginatedResponse<FileDTO> {
        var filtered = files
        
        // Apply filters
        params.size?.let { s -> filtered = filtered.filter { it.latestSize == s } }
        params.minSize?.let { min -> filtered = filtered.filter { (it.latestSize ?: 0) >= min } }
        params.maxSize?.let { max -> filtered = filtered.filter { (it.latestSize ?: 0) <= max } }
        params.filename?.let { f -> filtered = filtered.filter { (it.latestFilename ?: "").lowercase().contains(f.lowercase()) } }
        params.contentType?.let { ct -> filtered = filtered.filter { (it.latestContentType ?: "").equals(ct, ignoreCase = true) } }
        params.ownerId?.let { oid -> filtered = filtered.filter { it.ownerId == oid } }
        params.department?.let { dep -> filtered = filtered.filter { it.department == dep } }
        params.organization?.let { org -> filtered = filtered.filter { resolveFileOrganization(it) == org } }
        params.createdAt?.let { ca -> filtered = filtered.filter { it.createdAt == ca } }
        params.createdAfter?.let { ca -> filtered = filtered.filter { it.createdAt >= ca } }
        params.createdBefore?.let { cb -> filtered = filtered.filter { it.createdAt < cb } }
        
        // Apply sorting
        val sorted = when (params.sort?.field) {
            SortField.SIZE -> if (params.sort.direction == SortDirection.DESC)
                filtered.sortedByDescending { it.latestSize } else filtered.sortedBy { it.latestSize }
            SortField.FILENAME -> if (params.sort.direction == SortDirection.DESC)
                filtered.sortedByDescending { it.latestFilename } else filtered.sortedBy { it.latestFilename }
            SortField.CONTENT_TYPE -> if (params.sort.direction == SortDirection.DESC)
                filtered.sortedByDescending { it.latestContentType } else filtered.sortedBy { it.latestContentType }
            SortField.CREATED_AT -> if (params.sort.direction == SortDirection.DESC)
                filtered.sortedByDescending { it.createdAt } else filtered.sortedBy { it.createdAt }
            else -> filtered.sortedByDescending { it.createdAt } // Default: created_at desc
        }
        
        // Apply pagination
        val page = params.page ?: 0
        val pageSize = params.pageSize ?: 10
        val totalElements = sorted.size.toLong()
        val totalPages = ((totalElements + pageSize - 1) / pageSize).toInt()
        
        val startIndex = page * pageSize
        val endIndex = minOf(startIndex + pageSize, sorted.size)
        val pageContent = if (startIndex < sorted.size) sorted.subList(startIndex, endIndex) else emptyList()
        
        val items = pageContent.map { it.toDTOWithResolvedOrganization() }
        return PaginatedResponse(
            items = items,
            page = page,
            pageSize = pageSize,
            totalElements = totalElements,
            totalPages = totalPages
        )
    }

    @Transactional
    fun getFilteredFiles(params: FileQuery): PaginatedResponse<FileDTO> {
        logger.debug("\n\t[DEBUG] [file_service][get_filtered] Starting to build filtered response\n\tparams={}", params)

        val currentUserId = getCurrentUserId()
        val currentUserRoles = getCurrentUserRoles()
        val isAdmin = currentUserRoles.any { it.equals("admin", ignoreCase = true) }
        
        // Get all files (filtered by owner if not admin)
        val allFiles = if (isAdmin) {
            fileRepository.findAll().filter { !it.deleted }
        } else {
            fileRepository.findAll().filter { !it.deleted && it.ownerId == currentUserId }
        }

        logger.info("\n\t [INFO] [file_service][get_filtered] Retrieved files {}", allFiles)
        return applyFiltersAndPaginate(allFiles, params)
    }
    
    @Transactional
    fun getMyFiles(params: FileQuery): PaginatedResponse<FileDTO> {
        logger.debug("\n\t[DEBUG] [file_service][get_my_files] Getting my files\n\tparams={}", params)
        val allFiles = getMyFilesRaw()
        return applyFiltersAndPaginate(allFiles, params)
    }

    @Transactional
    fun getAllFiles(params: FileQuery): PaginatedResponse<FileDTO> {
        logger.debug("\n\t[DEBUG] [file_service][get_all_files] Getting all files (admin)\n\tparams={}", params)
        val allFiles = getAllFilesRaw()
        return applyFiltersAndPaginate(allFiles, params)
    }

    @Transactional
    fun getDepartmentFiles(params: FileQuery): PaginatedResponse<FileDTO> {
        logger.debug("\n\t[DEBUG] [file_service][get_department_files] Getting department files\n\tparams={}", params)
        val allFiles = getDepartmentFilesRaw()
        if (allFiles.isEmpty()) {
            return PaginatedResponse(emptyList(), 0, params.pageSize ?: 10, 0, 0)
        }
        return applyFiltersAndPaginate(allFiles, params)
    }

    @Transactional
    fun getSharedFiles(params: FileQuery): PaginatedResponse<FileDTO> {
        logger.debug("\n\t[DEBUG] [file_service][get_shared_files] Getting shared files\n\tparams={}", params)
        val allFiles = getSharedFilesRaw()
        if (allFiles.isEmpty()) {
            return PaginatedResponse(emptyList(), 0, params.pageSize ?: 10, 0, 0)
        }
        return applyFiltersAndPaginate(allFiles, params)
    }

    fun getFileById(id: String): FileDTO {
        val span = tracer.nextSpan().name("FileService.getFileById").start()
        try {
            tracer.withSpan(span).use {
                span.tag("file.id", id)
                logger.debug("\n\t[DEBUG] [file_service][get_by_id] Retrieving file by id\n\tfileId={}", id)
                val file = fileRepository.findById(UUID.fromString(id)).orElse(null)
                if (file == null || file.deleted) {
                    logger.warn("\n\t[WARNING] [file_service][get_by_id] File not found or deleted\n\tfileId={}", id)
                    throw FileNotFoundException("File not found")
                }

                // Authorization check: owner, admin, same department user, or shared user (READ or WRITE)
                val currentUserId = getCurrentUserId()
                val roles = getCurrentUserRoles()
                val isAdmin = roles.any { it.equals("admin", ignoreCase = true) }

                var allowed = false
                if (file.ownerId == currentUserId || isAdmin) allowed = true
                if (!allowed) {
                    allowed = isSameDepartmentAndOrganization(file)
                }
                if (!allowed) {
                    val share = fileShareRepository.findByFileIdAndSharedWith(UUID.fromString(id), currentUserId)
                    if (share != null) allowed = true // Both READ and WRITE can get file
                }

                if (!allowed) throw AccessDeniedException("Access denied: insufficient permissions to view file")

                logger.info(
                    "\n\t[INFO] [file_service][get_by_id] File found\n\tfileId= {}\n\tlatestFilename={}",
                    id,
                    file.latestFilename
                )
                return file.toDTOWithResolvedOrganization()
                }
            } catch (e: FileNotFoundException) {
                throw e
            } catch (e: AccessDeniedException) {
                throw e
            } catch (e: Exception) {
                logger.error("\n\t[ERROR] [file_service][get_by_id] Failed to retrieve file\n\tfileId={}", id, e)
                throw PersistenceException("Failed to retrieve file", e)
            }

        }

    @Transactional
    fun patchMetadata(id: String, update: MetadataUpdate): FileDTO {
        try {
            logger.debug(
                "\n\t[DEBUG] [file_service][patch_metadata] Starting to update file metadata\n\tfileId={}\n\tupdate={}",
                id,
                update
            )
            val currentUserId = getCurrentUserId()

            val roles = getCurrentUserRoles()
            val isAdmin = roles.any { it.equals("admin", ignoreCase = true) }
            val isAiWorker = roles.any { it.equals("ai-worker", ignoreCase = true) }
            val isManager = roles.any { it.equals("manager", ignoreCase = true) }

            val uuid = UUID.fromString(id)
            val file = fileRepository.findById(uuid).orElse(null) ?: throw FileNotFoundException("File $id not found")

            // Authorization: owner, admin, ai-worker, department manager, or WRITE share
            var allowed = false
            if (file.ownerId == currentUserId || isAdmin || isAiWorker) allowed = true
            if (!allowed && isManager) {
                allowed = isSameDepartmentAndOrganization(file)
            }
            if (!allowed) {
                val share = fileShareRepository.findByFileIdAndSharedWith(uuid, currentUserId)
                if (share != null && share.permission == Permission.WRITE) allowed = true
            }
            
            if (!allowed) throw AccessDeniedException("Access denied: insufficient permissions to update file metadata")

            update.filename?.let { fn ->
                if (fn.isBlank()) throw InvalidFileNameException("Filename must not be blank")
                file.latestFilename = fn
            }

            val saved = fileRepository.save(file).toDTOWithResolvedOrganization()
            logger.info("\n\t[INFO] [file_service][patch_metadata] File metadata updated\n\tuploadId={}", id)
            return saved

        } catch (e: FileNotFoundException) {
            logger.warn("\n\t[WARNING] [file_service][patch_metadata] File not found\n\tuploadId={}", id)
            throw e
        } catch (e: AccessDeniedException) {
            throw e
        } catch (e: InvalidFileNameException) {
            logger.warn(
                "\n\t[WARNING] [file_service][patch_metadata] Invalid metadata\n\tuploadId={}\n\tmessage={}",
                id,
                e.message
            )
            throw e
        } catch (e: Exception) {
            logger.error(
                "\n\t[ERROR] [file_service][patch_metadata] Failed to update file metadata\n\tuploadId={}",
                id,
                e
            )
            throw PersistenceException("Failed to update file metadata", e)
        }
    }

    @Transactional
    fun softDelete(id: String) {
        val currentUserId = getCurrentUserId()
        val isAdmin = getCurrentUserRoles().any { it.equals("admin", ignoreCase = true) }
        val isManager = getCurrentUserRoles().any { it.equals("manager", ignoreCase = true) }
        val currentDept = getCurrentUserDepartment(userDetailServiceClient)
        val currentOrganization = getCurrentUserOrganization(userDetailServiceClient)

        val file = fileRepository.findById(UUID.fromString(id)).orElse(null)
            ?: throw FileNotFoundException("File $id not found")

        if(!isAdmin && isManager) {
            if(!isSameDepartmentAndOrganization(file, currentDept, currentOrganization)) {
                throw AccessDeniedException("Non hai i permessi per eliminare questo file.")
            }
        } else if (file.ownerId != currentUserId && !isAdmin) {
            throw AccessDeniedException("Non hai i permessi per eliminare questo file.")
        }
        logger.debug("\n\t[DEBUG] [file_service][soft_delete] Request to soft-delete file\n\tfileId={}", id)
        try {
            val uuid = UUID.fromString(id)
            val file = fileRepository.findById(uuid).orElse(null)
            if (file == null) {
                logger.warn("\n\t[WARNING] [file_service][soft_delete] File not found\n\tfileId={}", id)
                throw FileNotFoundException("File $id not found")
            }

            file.deleted = true

            fileRepository.save(file)
            logger.info("\n\t[INFO] [file_service][soft_delete] File soft-deleted (metadata)\n\tfileId={}", id)
        } catch (e: FileNotFoundException) {
            throw e
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [file_service][soft_delete] Failed to soft-delete file\n\tfileId={}", id, e)
            throw PersistenceException("Failed to soft-delete file", e)
        }
    }

    fun prepareDownload(id: String): DownloadPayload {
        val span = tracer.nextSpan().name("FileService.prepareDownload").start()
        try {
            tracer.withSpan(span).use {
                span.tag("file.id", id)
                logger.debug(
                    "\n\t[DEBUG] [file_service][prepare_download] Starting prepare download\n\tuploadId={}",
                    id
                )

                val currentUserId = getCurrentUserId()
                val roles = getCurrentUserRoles()
                val isAdmin = roles.any { it.equals("admin", ignoreCase = true) }
                val isAiWorker = roles.any { it.equals("ai-worker", ignoreCase = true) }

                val file = fileRepository.findById(UUID.fromString(id)).orElse(null)
                    ?: throw FileNotFoundException("File not found")

                var allowed = false

                if (file.ownerId == currentUserId || isAdmin || isAiWorker) allowed = true
                if (!allowed) {
                    allowed = isSameDepartmentAndOrganization(file)
                }
                if (!allowed) {
                    try {
                        val share = fileShareRepository.findByFileIdAndSharedWith(UUID.fromString(id), currentUserId)
                        // Both READ and WRITE permissions allow download
                        if (share != null) allowed = true
                    } catch (ex: Exception) {
                        logger.warn(
                            "\n\t[WARNING] [file_service][prepare_download] Error checking file shares\n\tfileId={}\n\tuserId={}\n\tmessage={}",
                            id,
                            currentUserId,
                            ex.message
                        )
                    }
                }

                if (!allowed) throw AccessDeniedException("Access denied: insufficient permissions to download file")

                val objectKey = file.currentVersion?.objectKey
                if (objectKey.isNullOrBlank()) throw StorageNotFoundException("File has no object key")

                val sizeOnStorage = storageService.statObjectSize(objectKey)

                val input = storageService.getObject(objectKey)
                val resource = InputStreamResource(input)
                val mediaType = try {
                    MediaType.parseMediaType(file.latestContentType!!)
                } catch (_: Exception) {
                    MediaType.APPLICATION_OCTET_STREAM
                }

                logger.info(
                    "\n\t[INFO] [file_service][prepare_download] Download preparation completed\n\tfileId={}\n\tfilename={}\n\tobjectKey={}",
                    id,
                    file.latestFilename,
                    objectKey
                )
                span.tag("file.objectKey", objectKey)
                span.event("download_prepared")
                return DownloadPayload(resource, mediaType, sizeOnStorage, file.latestFilename!!)
            }
        }catch (e: Exception) {
            span.error(e)
            throw e
        } finally {
            span.end()
        }
    }

    @Transactional
    fun updateAiMetadata(fileId: String, request: AiMetadataRequestDTO): AiMetadataResponseDTO {
        val span = tracer.nextSpan().name("FileService.updateAiMetadata").start()
        try {
            tracer.withSpan(span).use {
                span.tag("file.id", fileId)
                span.tag("ai.status", request.status.name)
                span.event("ai_metadata_received")

                logger.info(
                    "\n\t[INFO] [file_service][update_ai_metadata] Updating AI metadata\n\tfileId={}\n\tstatus={}",
                    fileId,
                    request.status
                )

                val uuid = UUID.fromString(fileId)
                val file = fileRepository.findById(uuid).orElseThrow {
                    FileNotFoundException("File $fileId not found")
                }

                val fileVersion =
                    file.currentVersion ?: throw FileNotFoundException("File $fileId has no current version")

                fileVersion.aiProcessingStatus = request.status
                fileVersion.aiSummary = request.summary
                fileVersion.aiTags = request.tags?.joinToString(",")
                fileVersion.aiSensitivity = request.sensitivity
                fileVersion.aiProcessedAt = Instant.now()
                fileVersion.aiErrorMessage = request.errorMessage
                // A fresh AI run invalidates any previous manual validation.
                fileVersion.aiValidationAccepted = null
                fileVersion.aiValidationFeedback = null
                fileVersion.aiValidatedAt = null
                fileVersion.aiValidatedBy = null

                fileRepository.save(file)
                span.event("ai_metadata_persisted")

                logger.info(
                    "\n\t[INFO] [file_service][update_ai_metadata] AI metadata updated successfully\n\tfileId={}",
                    fileId
                )

                return fileVersion.toAiMetadataResponse()
            }
        }catch (e: Exception) {
            span.error(e)
            throw e
        } finally {
            span.end()
        }
    }

    @Transactional
    fun getAiMetadata(fileId: String): AiMetadataResponseDTO {
        logger.debug("\n\t[DEBUG] [file_service][get_ai_metadata] Fetching AI metadata\n\tfileId={}", fileId)

        val fileUuid = UUID.fromString(fileId)
        val file = fileRepository.findById(fileUuid).orElseThrow {
            FileNotFoundException("File $fileId not found")
        }

        val fileVersion = file.currentVersion
            ?: file.versions.maxByOrNull { it.versionNumber }
            ?: throw FileNotFoundException("File $fileId has no current version")

        val currentUserId = getCurrentUserId()
        val currentRoles = getCurrentUserRoles()

        if (!canReadFile(file, currentUserId, currentRoles)) {
            throw AccessDeniedException("Access denied: insufficient permissions to view AI metadata")
        }

        return fileVersion.toAiMetadataResponse()
    }

    @Transactional
    fun retryAiProcessing(fileId: String): AiMetadataResponseDTO {
        val fileUuid = UUID.fromString(fileId)
        val file = fileRepository.findById(fileUuid).orElseThrow {
            FileNotFoundException("File $fileId not found")
        }
        val fileVersion = file.currentVersion ?: throw FileNotFoundException("File $fileId has no current version")

        val currentUserId = getCurrentUserId()
        val currentRoles = getCurrentUserRoles()
        if (!canManageFile(file, currentUserId, currentRoles)) {
            throw AccessDeniedException("Access denied: insufficient permissions to retry AI processing")
        }

        if (fileVersion.aiProcessingStatus != AiProcessingStatus.FAILED) {
            throw InvalidAiAnalysisStateException("Retry is allowed only when AI status is FAILED")
        }

        fileVersion.aiProcessingStatus = AiProcessingStatus.PENDING
        fileVersion.aiSummary = null
        fileVersion.aiTags = null
        fileVersion.aiSensitivity = null
        fileVersion.aiProcessedAt = null
        fileVersion.aiErrorMessage = null
        fileVersion.aiValidationAccepted = null
        fileVersion.aiValidationFeedback = null
        fileVersion.aiValidatedAt = null
        fileVersion.aiValidatedBy = null

        fileRepository.save(file)

        publishOutboxEvent(
            file = file,
            fileVersion = fileVersion,
            type = "FILE_REPROCESS_REQUESTED",
            trigger = AiEventTrigger.REPROCESS,
            validationAccepted = null,
            feedback = null,
        )

        return fileVersion.toAiMetadataResponse()
    }

    @Transactional
    fun validateAiAnalysis(fileId: String, request: AiAnalysisValidateRequestDTO): AiMetadataResponseDTO {
        val fileUuid = UUID.fromString(fileId)
        val file = fileRepository.findById(fileUuid).orElseThrow {
            FileNotFoundException("File $fileId not found")
        }
        val fileVersion = file.currentVersion ?: throw FileNotFoundException("File $fileId has no current version")

        val currentUserId = getCurrentUserId()
        val currentRoles = getCurrentUserRoles()
        if (!canManageFile(file, currentUserId, currentRoles)) {
            throw AccessDeniedException("Access denied: insufficient permissions to validate AI analysis")
        }

        fileVersion.aiValidationAccepted = request.accepted
        fileVersion.aiValidationFeedback = request.feedback?.trim()?.ifBlank { null }
        fileVersion.aiValidatedAt = Instant.now()
        fileVersion.aiValidatedBy = currentUserId

        fileRepository.save(file)

        publishOutboxEvent(
            file = file,
            fileVersion = fileVersion,
            type = "FILE_VALIDATION_SUBMITTED",
            trigger = AiEventTrigger.VALIDATE,
            validationAccepted = request.accepted,
            feedback = request.feedback,
        )

        return fileVersion.toAiMetadataResponse()
    }

    @Transactional
    fun reprocessAiAnalysis(fileId: String, request: AiAnalysisReprocessRequestDTO): AiMetadataResponseDTO {
        val fileUuid = UUID.fromString(fileId)
        val file = fileRepository.findById(fileUuid).orElseThrow {
            FileNotFoundException("File $fileId not found")
        }
        val fileVersion = file.currentVersion ?: throw FileNotFoundException("File $fileId has no current version")

        val currentUserId = getCurrentUserId()
        val currentRoles = getCurrentUserRoles()
        if (!canManageFile(file, currentUserId, currentRoles)) {
            throw AccessDeniedException("Access denied: insufficient permissions to reprocess AI analysis")
        }

        fileVersion.aiProcessingStatus = AiProcessingStatus.PENDING
        fileVersion.aiSummary = null
        fileVersion.aiTags = null
        fileVersion.aiSensitivity = null
        fileVersion.aiProcessedAt = null
        fileVersion.aiErrorMessage = null
        fileVersion.aiValidationAccepted = null
        fileVersion.aiValidationFeedback = null
        fileVersion.aiValidatedAt = null
        fileVersion.aiValidatedBy = null

        fileRepository.save(file)

        publishOutboxEvent(
            file = file,
            fileVersion = fileVersion,
            type = "FILE_REPROCESS_REQUESTED",
            trigger = AiEventTrigger.REPROCESS,
            validationAccepted = null,
            feedback = request.feedback,
        )

        return fileVersion.toAiMetadataResponse()
    }

    @Transactional
    fun queryDocuments(request: FileQueryRequest): FileQueryResponse {
        logger.debug("\n\t [DEBUG] [file_service][query_documents] Querying documents with AI\n\trequest={}", request)

        val currentUserId = getCurrentUserId()
        val currentRoles = getCurrentUserRoles()

        val isAdmin = currentRoles.any { it.equals("admin", ignoreCase = true) }
        val isManager = currentRoles.any { it.equals("manager", ignoreCase = true) }
        val isStaff = currentRoles.any { it.equals("staff", ignoreCase = true) }

        logger.info("\n\t{}", request)

        val allVisibleFiles = when {
            isAdmin -> getAllFilesRaw()
            isStaff -> when (request.scope) {
                "my" -> getMyFilesRaw()
                "department" -> getDepartmentFilesRaw()
                "shared" -> getSharedFilesRaw()
                else -> (getMyFilesRaw() + getDepartmentFilesRaw() + getSharedFilesRaw()).distinctBy { it.id }
            }
            isManager -> when (request.scope) {
                "my" -> getMyFilesRaw()
                "department" -> getDepartmentFilesRaw()
                else -> (getMyFilesRaw() + getDepartmentFilesRaw()).distinctBy { it.id }
            }
            else -> getMyFilesRaw()
        }

        val filteredFiles = if (!request.fileId.isNullOrBlank()) {
            val target = allVisibleFiles.firstOrNull { it.id?.toString() == request.fileId }
                ?: throw AccessDeniedException("Access denied: you cannot query this file")
            listOf(target)
        } else {
            allVisibleFiles
        }

        logger.info("\n\t [INFO] [file_service][query_documents] Query document: $filteredFiles")

        val visibleVersionIds = filteredFiles.mapNotNull { it.currentVersion?.id?.toString() }
        val fileNameByVersionId = filteredFiles.mapNotNull { file ->
            val versionId = file.currentVersion?.id?.toString() ?: return@mapNotNull null
            versionId to (file.latestFilename ?: file.currentVersion?.filename)
        }.toMap()

        logger.info("\n\t [INFO] [file_service][query_documents] Query document: $visibleVersionIds")

        val userDisplayName = resolveUserDisplayName(currentUserId)
        val userDepartment = getCurrentUserDepartment(userDetailServiceClient)
        val ragResponse = aiProcessingServiceClient.queryDocuments(
            AiRagQueryRequest(
                question = request.question,
                userId = currentUserId,
                userName = userDisplayName,
                userDepartment = userDepartment,
                topK = request.topK,
                filterByFileVersionIds = visibleVersionIds.ifEmpty { null },
            )
        ) ?: throw PersistenceException("Failed to query AI processing service")

        val mappedSources = ragResponse.sources.map { source ->
            FileQuerySource(
                fileVersionId = source.fileVersionId,
                fileName = fileNameByVersionId[source.fileVersionId],
                chunkIndex = source.chunkIndex,
                preview = source.content.take(220),
            )
        }

        return FileQueryResponse(
            answer = ragResponse.answer,
            sources = mappedSources,
            totalChunksFound = ragResponse.totalChunksFound,
        )
    }

    private fun canReadFile(file: File, currentUserId: String, currentRoles: List<String>): Boolean {
        val isAdmin = currentRoles.any { it.equals("admin", ignoreCase = true) }
        if (isAdmin || file.ownerId == currentUserId) return true

        if (isSameDepartmentAndOrganization(file)) {
            return true
        }

        return file.id?.let { fileShareRepository.findByFileIdAndSharedWith(it, currentUserId) != null } ?: false
    }

    private fun canManageFile(file: File, currentUserId: String, currentRoles: List<String>): Boolean {
        val isAdmin = currentRoles.any { it.equals("admin", ignoreCase = true) }
        if (isAdmin || file.ownerId == currentUserId) return true

        val isManager = currentRoles.any { it.equals("manager", ignoreCase = true) }
        if (isManager) {
            if (isSameDepartmentAndOrganization(file)) {
                return true
            }
        }

        return file.id?.let {
            try {
                fileShareRepository.findByFileIdAndSharedWith(it, currentUserId)?.permission == Permission.WRITE
            } catch (_: Exception) {
                false
            }
        } ?: false
    }

    private fun isSameDepartmentAndOrganization(file: File): Boolean {
        val currentDept = getCurrentUserDepartment(userDetailServiceClient)
        val currentOrganization = getCurrentUserOrganization(userDetailServiceClient)
        return isSameDepartmentAndOrganization(file, currentDept, currentOrganization)
    }

    private fun isSameDepartmentAndOrganization(file: File, currentDept: String?, currentOrganization: String?): Boolean {
        if (file.department.isNullOrBlank() || currentDept.isNullOrBlank() || file.department != currentDept) {
            return false
        }

        val fileOrganization = resolveFileOrganization(file)
        if (fileOrganization.isNullOrBlank() || currentOrganization.isNullOrBlank()) {
            return false
        }

        return fileOrganization == currentOrganization
    }

    private fun resolveFileOrganization(file: File): String? {
        file.organization?.let { return it }
        val ownerId = runCatching { UUID.fromString(file.ownerId) }.getOrNull() ?: return null
        return userDetailServiceClient.getUserById(ownerId)?.organization
    }

    private fun File.toDTOWithResolvedOrganization(): FileDTO {
        return toDTO().copy(
            organization = resolveFileOrganization(this),
        )
    }

    private fun publishOutboxEvent(
        file: File,
        fileVersion: com.tusuploaderservice.models.FileVersion,
        type: String,
        trigger: AiEventTrigger,
        validationAccepted: Boolean?,
        feedback: String?,
    ) {
        val ownerIdUuid = UUID.fromString(file.ownerId)
        val currentUserId = getCurrentUserId()
        val actorUserUuid = runCatching { UUID.fromString(currentUserId) }.getOrNull()
        val currentTraceId = tracer.currentSpan()?.context()?.traceId()

        val payload = FileUploadedEventDTO(
            fileVersionId = fileVersion.id ?: throw PersistenceException("Current file version id is missing"),
            fileId = file.id ?: throw PersistenceException("File id is missing"),
            ownerUserId = ownerIdUuid,
            ownerUsername = resolveUserDisplayName(file.ownerId),
            ownerDepartment = file.department,
            filename = fileVersion.filename,
            contentType = fileVersion.contentType,
            trigger = trigger,
            validationAccepted = validationAccepted,
            feedback = feedback,
            actorUserId = actorUserUuid,
            actorUsername = resolveUserDisplayName(currentUserId),
            traceId = currentTraceId,
        )

        val event = FilesOutboxEvents(
            aggregateType = "File",
            aggregateId = payload.fileId.toString(),
            type = type,
            payload = objectMapper.writeValueAsString(payload),
        )

        outboxRepository.save(event)
    }

    private fun resolveUserDisplayName(userId: String?): String? {
        val uuid = runCatching { UUID.fromString(userId) }.getOrNull() ?: return null
        return userDetailServiceClient.getUserById(uuid)?.fullName
    }

    private fun com.tusuploaderservice.models.FileVersion.toAiMetadataResponse(): AiMetadataResponseDTO {
        return AiMetadataResponseDTO(
            status = aiProcessingStatus,
            summary = aiSummary,
            tags = aiTags?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() },
            sensitivity = aiSensitivity,
            processedAt = aiProcessedAt,
            errorMessage = aiErrorMessage,
            validationAccepted = aiValidationAccepted,
            validationFeedback = aiValidationFeedback,
            validatedAt = aiValidatedAt,
            validatedBy = aiValidatedBy,
        )
    }
}
