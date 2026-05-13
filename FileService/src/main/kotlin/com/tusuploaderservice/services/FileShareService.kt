package com.tusuploaderservice.services

import com.tusuploaderservice.exceptions.FileNotFoundException
import com.tusuploaderservice.exceptions.InvalidUserIdException
import com.tusuploaderservice.exceptions.ShareAlreadyExistsException
import com.tusuploaderservice.exceptions.UserNotFoundException
import com.tusuploaderservice.exceptions.AccessDeniedException
import com.tusuploaderservice.security.getCurrentUserId
import com.tusuploaderservice.security.getCurrentUserRoles
import com.tusuploaderservice.security.getCurrentUserDepartment
import com.tusuploaderservice.security.getCurrentUserOrganization
import com.tusuploaderservice.models.FileShare
import com.tusuploaderservice.dtos.FileShareDTO
import com.tusuploaderservice.dtos.Role
import com.tusuploaderservice.dtos.toDTO
import com.tusuploaderservice.exceptions.InvalidUserRoleException
import com.tusuploaderservice.models.Permission
import com.tusuploaderservice.repositories.FileRepository
import com.tusuploaderservice.repositories.FileShareRepository
import jakarta.transaction.Transactional
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class FileShareService(
    private val fileShareRepository: FileShareRepository,
    private val fileRepository: FileRepository,
    private val userDetailServiceClient: UserDetailServiceClient
) {

    private val logger: Logger = LoggerFactory.getLogger(FileShareService::class.java)

    @Transactional
    fun createShare(fileId: UUID, userId: String, permission: Permission): FileShareDTO {
        logger.debug("\n\t[DEBUG] [file_share_service][create_share] Creating share\n\tfileId={}\n\tuserId={}\n\tpermission={}", fileId, userId, permission)

        val currentUserId = getCurrentUserId()
        val currentUserRoles = getCurrentUserRoles()
        val isAdmin = currentUserRoles.any { it.equals("admin", ignoreCase = true) }
        val isManager = currentUserRoles.any { it.equals("manager", ignoreCase = true) }

        // Check if file exists
        val file = fileRepository.findById(fileId)
            .orElseThrow { FileNotFoundException("File not found with id: $fileId") }

        // Check if current user is manager of the file's department
        val isManagerOfFileDepartment = isManager && isSameDepartmentAndOrganization(file)

        if (file.ownerId != currentUserId && !isAdmin && !isManagerOfFileDepartment) {
            logger.warn("\n\t[WARNING] [file_share_service][create_share] Access denied. User is not the owner, admin, or manager of file department.\n\tfileId={}\n\tcurrentUserId={}", fileId, currentUserId)
            throw AccessDeniedException("Access denied: Only the file owner, an administrator, or a manager of the file's department can create shares.")
        }

        // Check if user exists
        val userIdUUID = try {
            UUID.fromString(userId)
        } catch (_: IllegalArgumentException) {
            logger.warn("\n\t[WARNING] [file_share_service][create_share] Invalid user id format\n\tuserId={}", userId)
            throw InvalidUserIdException("Invalid user ID format: $userId")
        }

        if (!userDetailServiceClient.userExists(userIdUUID)) {
            logger.warn("\n\t[WARNING] [file_share_service][create_share] User not found in user-service\n\tuserId={}", userId)
            throw UserNotFoundException("User not found with id: $userId")
        }

        val shareUser = userDetailServiceClient.getUserById(userIdUUID)!!
        if(shareUser.role != Role.STAFF) {
            logger.warn("\n\t [WARNING] [file_share_service][create_share] Cannot share a file to a non STAFF user")
            throw InvalidUserRoleException("Invalid user role for user: $userId")
        }

        // Check if share already exists
        fileShareRepository.findByFileIdAndSharedWith(fileId, userId)?.let {
            logger.warn("\n\t[WARNING] [file_share_service][create_share] Share already exists\n\tfileId={}\n\tuserId={}", fileId, userId)
            throw ShareAlreadyExistsException("Share already exists for file $fileId and user $userId")
        }

        // Create share
        val share = FileShare(
            file = file,
            sharedWith = userId,
            permission = permission
        )

        val saved = fileShareRepository.save(share)
        logger.info("\n\t[INFO] [file_share_service][create_share] Share created\n\tshareId={}\n\tfileId={}\n\tuserId={}", saved.id, fileId, userId)
        val userDto = try {
            val uuid = UUID.fromString(userId)
            userDetailServiceClient.getUserById(uuid)
        } catch (_: IllegalArgumentException) {
            null
        }

        val fileDto = saved.file?.toDTO()
        return saved.toDTO(userDto, fileDto)
    }

    @Transactional
    fun getSharesForFile(fileId: UUID): List<FileShareDTO> {
        logger.debug("\n\t[DEBUG] [file_share_service][get_shares_for_file] Retrieving shares for file\n	fileId={}", fileId)
        val currentUserId = getCurrentUserId()
        val roles = getCurrentUserRoles()
        val isAdmin = roles.contains("ADMIN")
        val isManager = roles.contains("MANAGER")

        // Check if file exists
        if (!fileRepository.existsById(fileId)) {
            logger.warn("\n\t[WARNING] [file_share_service][get_shares_for_file] File not found\n	fileId={}", fileId)
            throw FileNotFoundException("File not found with id: $fileId")
        }
        val file = fileRepository.findById(fileId)
            .orElseThrow { FileNotFoundException("File not found with id: $fileId") }

        val currentUserShare = fileShareRepository.findByFileIdAndSharedWith(fileId, currentUserId)
        if (file.ownerId != currentUserId && !isAdmin) {
            val currentDept = getCurrentUserDepartment(userDetailServiceClient)
            val sameDepartment = isSameDepartmentAndOrganization(file)

            if (!(isManager && sameDepartment)) {
                if (currentUserShare != null) {
                    return listOf(currentUserShare.toDTO(userDetailServiceClient.getUserById(UUID.fromString(currentUserId)), currentUserShare.file?.toDTO()))
                }
                logger.warn(
                    "\n\t[WARNING] [file_share_service][get_shares_for_file] Access denied. Not owner/admin/department manager.\n	fileId={}\n	fileDept={}\n	userId={}\n	userDept={}",
                    fileId,
                    file.department,
                    currentUserId,
                    currentDept
                )
                throw AccessDeniedException("Access denied: Only the file owner, admin, or department manager can view file shares.")
            }
        }

        val res = fileShareRepository.findByFileId(fileId)
        logger.info("\n\t[INFO] [file_share_service][get_shares_for_file] Shares retrieved\n	fileId={}\n	count={}", fileId, res.size)
        return res.map { share ->
            val userDto = try {
                val uuid = UUID.fromString(share.sharedWith)
                userDetailServiceClient.getUserById(uuid)
            } catch (_: IllegalArgumentException) {
                null
            }
            println(userDto.toString())
            val fileDto = share.file?.toDTO()
            share.toDTO(userDto, fileDto)
        }
    }

    @Transactional
    fun getFilesSharedWithUser(userId: String): List<FileShareDTO> {
        logger.debug("\n\t[DEBUG] [file_share_service][get_files_shared_with_user] Retrieving shares for user\n\tuserId={}", userId)
        val currentUserId = getCurrentUserId()
        val isAdmin = getCurrentUserRoles().any { it.equals("admin", ignoreCase = true) }

        if (userId != currentUserId && !isAdmin) {
            throw AccessDeniedException("Access denied: Users can only retrieve shares intended for their own ID.")
        }

        // Check if user exists
        val userIdUUID = try {
            UUID.fromString(userId)
        } catch (_: IllegalArgumentException) {
            logger.warn("\n\t[WARNING] [file_share_service][get_files_shared_with_user] Invalid user id format\n\tuserId={}", userId)
            throw InvalidUserIdException("Invalid user ID format: $userId")
        }
        if (!userDetailServiceClient.userExists(userIdUUID)) {
            logger.warn("\n\t[WARNING] [file_share_service][get_files_shared_with_user] User not found in user-service\n\tuserId={}", userId)
            throw UserNotFoundException("User not found with id: $userId")
        }

        val res = fileShareRepository.findBySharedWith(userId)
        logger.info("\n\t[INFO] [file_share_service][get_files_shared_with_user] Shares retrieved for user before filtering deleted files\n\tuserId={}\n\tcount={}", userId, res.size)

        val filtered = res.filter { share -> share.file?.deleted != true }
        if(filtered.size != res.size) logger.info("\n\t[INFO] [file_share_service][get_files_shared_with_user] Filtered out shares pointing to deleted files\n\tuserId={}\n\toriginalCount={}\n\tfilteredCount={}", userId, res.size, filtered.size)

        println(filtered)

        return filtered.map { share ->
            val userDto = try {
                UUID.fromString(share.sharedWith).let { userDetailServiceClient.getUserById(it) }
            } catch (_: IllegalArgumentException) {
                null
            }
            val fileDto = share.file?.toDTO()
            share.toDTO(userDto, fileDto)
        }
    }

    @Transactional
    fun deleteShare(fileId: UUID, shareId: UUID) {
        logger.debug("\n\t[DEBUG] [file_share_service][delete_share] Deleting share\n\tfileId={}\n\tshareId={}", fileId, shareId)
        val currentUserId = getCurrentUserId()
        val currentUserRoles = getCurrentUserRoles()
        val isAdmin = currentUserRoles.any { it.equals("admin", ignoreCase = true) }
        val isManager = currentUserRoles.any { it.equals("manager", ignoreCase = true) }

        // Check if file exists
        if (!fileRepository.existsById(fileId)) {
            logger.warn("\n\t[WARNING] [file_share_service][delete_share] File not found\n\tfileId={}", fileId)
            throw FileNotFoundException("File not found with id: $fileId")
        }

        val file = fileRepository.findById(fileId)
            .orElseThrow { FileNotFoundException("File not found with id: $fileId") }
        
        // Check if this share exists and who it's shared with
        val share = fileShareRepository.findById(shareId)
            .orElse(null)
        
        // Check authorization: owner, admin, manager of file's department, OR the user the file is shared with
        val isManagerOfFileDepartment = isManager && isSameDepartmentAndOrganization(file)
        
        val isShareRecipient = share != null && share.sharedWith == currentUserId
        
        if (file.ownerId != currentUserId && !isAdmin && !isManagerOfFileDepartment && !isShareRecipient) {
            logger.warn("\n\t[WARNING] [file_share_service][delete_share] Access denied. User is not the owner, admin, manager of file's department, or share recipient.\n\tfileId={}\n\tcurrentUserId={}", fileId, currentUserId)
            throw AccessDeniedException("Access denied: Only the file owner, admin, manager of the file's department, or the share recipient can delete shares.")
        }

        val deleted = fileShareRepository.deleteByFileIdAndId(fileId, shareId)
        if (deleted == 0) {
            logger.warn("\n\t[WARNING] [file_share_service][delete_share] Share not found to delete\n\tfileId={}\n\tshareId={}", fileId, shareId)
            throw FileNotFoundException("Share not found with id: $shareId for file: $fileId")
        }
        logger.info("\n\t[INFO] [file_share_service][delete_share] Share deleted\n\tfileId={}\n\tshareId={}", fileId, shareId)
    }

    private fun isSameDepartmentAndOrganization(file: com.tusuploaderservice.models.File): Boolean {
        val currentUserDept = try { getCurrentUserDepartment(userDetailServiceClient) } catch (_: Exception) { null }
        val currentUserOrganization = try { getCurrentUserOrganization(userDetailServiceClient) } catch (_: Exception) { null }
        val fileOrganization = file.organization ?: runCatching {
            UUID.fromString(file.ownerId).let { userDetailServiceClient.getUserById(it)?.organization }
        }.getOrNull()

        return !file.department.isNullOrBlank() &&
                !currentUserDept.isNullOrBlank() &&
                file.department == currentUserDept &&
                !fileOrganization.isNullOrBlank() &&
                !currentUserOrganization.isNullOrBlank() &&
                fileOrganization == currentUserOrganization
    }
}
