package com.userdetailservice.services

import com.userdetailservice.dtos.CreateUserDTO
import com.userdetailservice.dtos.UpdateUserDTO
import com.userdetailservice.dtos.applyTo
import com.userdetailservice.dtos.toEntity
import com.userdetailservice.models.User
import com.userdetailservice.repositories.UserRepository
import com.userdetailservice.exceptions.UserNotFoundException
import com.userdetailservice.exceptions.UserAlreadyExistsException
import com.userdetailservice.exceptions.BadRequestException
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import java.util.*
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.security.access.prepost.PreAuthorize
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.jwt.Jwt
import java.util.Locale

@Service
class UserService(
    private val userRepository: UserRepository,
    private val keycloakAdminService: KeycloakAdminService
) {

    private val logger: Logger = LoggerFactory.getLogger(UserService::class.java)

    @PreAuthorize("isAuthenticated()")
    fun getAllUsers(
        page: Int,
        size: Int,
        fullName: String?,
        username: String?,
        email: String?,
        role: String?,
        department: String?,
        organization: String?,
        sort: String?
    ): Page<User> {
        logger.debug("\n\t[DEBUG] [user_service][get_all] Retrieving all users with filters\n\tpage={}\n\tsize={}\n\tfullName={}\n\temail={}\n\trole={}\n\tdepartment={}\n\torganization={}\n\tsort={}\n\tusername={}",
            page, size, fullName, email, role, department, organization, sort, username)
        logger.info("\n\t[INFO] [user_service][get_all] Retrieving all users with filters\n\tpage={}\n\tsize={}\n\tfullName={}\n\temail={}\n\trole={}\n\tdepartment={}\n\torganization={}\n\tsort={}\n\tusername={}",
            page, size, fullName, email, role, department, organization, sort, username)
        
        // Parse sort parameter (format: "field-direction")
        val sortParts = sort?.split("-") ?: listOf("fullName", "asc")
        val sortField = sortParts.getOrNull(0) ?: "fullName"
        val sortDirection = sortParts.getOrNull(1)?.uppercase() ?: "ASC"
        
        val sortObj = when (sortDirection) {
            "DESC" -> org.springframework.data.domain.Sort.by(sortField).descending()
            else -> org.springframework.data.domain.Sort.by(sortField).ascending()
        }
        
        val pageable = PageRequest.of(page, size, sortObj)
        
        // Fetch all users and apply filters in memory
        var users = userRepository.findAllByDeletedFalse(pageable).content
        
        fullName?.let { fn -> 
            users = users.filter { (it.fullName ?: "").lowercase().contains(fn.lowercase()) }
        }
        email?.let { em -> 
            users = users.filter { (it.email ?: "").lowercase().contains(em.lowercase()) }
        }
        username?.let { un ->
            users = users.filter { (it.username ?: "").lowercase().contains(un.lowercase()) }
        }
        role?.let { r -> 
            users = users.filter { (it.role.name ?: "").equals(r, ignoreCase = true) }
        }
        department?.let { d -> 
            users = users.filter { (it.department ?: "").lowercase().contains(d.lowercase()) }
        }
        organization?.let { o -> 
            users = users.filter { (it.organization ?: "").lowercase().contains(o.lowercase()) }
        }
        
        // Get total count for pagination
        val totalCount = userRepository.countByDeletedFalse()
        
        logger.info(
            "\n\t[INFO] [user_service][get_all] Retrieved filtered users\n\tpageNumber={}\n\tpageSize={}\n\tresultSize={}\n\ttotalElements={}",
            page,
            size,
            users.size,
            totalCount
        )
        
        return org.springframework.data.domain.PageImpl(users, pageable, totalCount)
    }

    fun getUserByIdOrThrow(id: UUID): User {
        logger.debug("\n\t[DEBUG] [user_service][get_by_id] Retrieving user by id\n\tuserId={}", id)
        try {
            val user = userRepository.findById(id).filter { !it.deleted }.orElseThrow { UserNotFoundException(id) }
            logger.info("\n\t[INFO] [user_service][get_by_id] User found\n\tuserId={}\n\temail={}", id, user.email)
            return user
        } catch (e: UserNotFoundException) {
            logger.warn("\n\t[WARNING] [user_service][get_by_id] User not found\n\tuserId={}", id)
            throw e
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [user_service][get_by_id] Failed to retrieve user\n\tuserId={}", id, e)
            throw e
        }
    }

    @PreAuthorize("hasRole('ADMIN')")
    fun createUser(createDTO: CreateUserDTO): User {
        logger.debug("\n\t[DEBUG] [user_service][create] Creating user\n\tcreateDTO={}", createDTO)

        if (createDTO.fullName.isBlank()) {
            logger.warn("\n\t[WARNING] [user_service][create] Validation failed: fullName blank")
            throw BadRequestException("fullName must not be blank")
        }

        validateUsername(createDTO.username)

        val emailRegex = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$")
        if (createDTO.email.isBlank() || !emailRegex.matches(createDTO.email)) {
            logger.warn(
                "\n\t[WARNING] [user_service][create] Validation failed: email invalid\n\temail={}",
                createDTO.email
            )
            throw BadRequestException("email is invalid")
        }

        if (createDTO.organization.isBlank()) {
            logger.warn("\n\t[WARNING] [user_service][create] Validation failed: organization blank")
            throw BadRequestException("organization must not be blank")
        }

        if (createDTO.password.isBlank() || createDTO.password.length < 6) {
            logger.warn("\n\t[WARNING] [user_service][create] Validation failed: password too short")
            throw BadRequestException("password must be at least 6 characters")
        }

        createDTO.storageQuota?.let {
            if (it < 0) {
                logger.warn(
                    "\n\t[WARNING] [user_service][create] Validation failed: storageQuota < 0\n\tstorageQuota={}",
                    it
                )
                throw BadRequestException("storageQuota must be >= 0")
            }
        }

        val user = createDTO.toEntity()
        val existingUsers = userRepository.findByFullNameOrEmailOrUsername(user.fullName, user.email, user.username)
        val softDeletedUser = existingUsers.firstOrNull { it.deleted }

        if (softDeletedUser != null) {
            logger.info(
                "\n\t[INFO] [user_service][create] Restoring soft-deleted user\n\tuserId={}",
                softDeletedUser.id
            )
            softDeletedUser.deleted = false
            softDeletedUser.fullName = user.fullName
            softDeletedUser.email = user.email
            softDeletedUser.username = user.username
            softDeletedUser.role = user.role
            softDeletedUser.organization = user.organization
            softDeletedUser.department = user.department
            softDeletedUser.storageQuota = user.storageQuota
            softDeletedUser.notes = user.notes
            
            // Create/update user in Keycloak
            try {
                keycloakAdminService.createUser(
                    username = user.username,
                    email = user.email,
                    password = createDTO.password,
                    firstName = user.fullName.split(" ").first(),
                    lastName = user.fullName.split(" ").drop(1).joinToString(" ").ifBlank { user.fullName.split(" ").first() },
                    role = user.role.name
                )
            } catch (e: Exception) {
                logger.warn("\n\t[WARNING] [user_service][create] Failed to create Keycloak user, continuing anyway", e)
            }
            
            val saved = userRepository.save(softDeletedUser)
            logger.info(
                "\n\t[INFO] [user_service][create] User restored\n\tuserId={}\n\temail={}",
                saved.id,
                saved.email
            )
            return saved
        }

        val activeUser = existingUsers.firstOrNull { !it.deleted }
        if (activeUser != null) {
            logger.warn("\n\t[WARNING] [user_service][create] Active user already exists\n\tuserId={}", activeUser.id)
            throw UserAlreadyExistsException(activeUser.id)
        }

        // Create user in Keycloak first
        var keycloakUserId: String? = null
        try {
            keycloakUserId = keycloakAdminService.createUser(
                username = user.username,
                email = user.email,
                password = createDTO.password,
                firstName = user.fullName.split(" ").first(),
                lastName = user.fullName.split(" ").drop(1).joinToString(" ").ifBlank { user.fullName.split(" ").first() },
                role = user.role.name
            )
            logger.info("\n\t[INFO] [user_service][create] User created in Keycloak\n\tkeycloakUserId={}", keycloakUserId)
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [user_service][create] Failed to create user in Keycloak", e)
            throw BadRequestException("Failed to create user in Keycloak: ${e.message}")
        }

        // Use Keycloak user ID as the local user ID for consistency
        if (keycloakUserId != null) {
            user.id = UUID.fromString(keycloakUserId)
        }

        val saved = userRepository.save(user)
        logger.info("\n\t[INFO] [user_service][create] User created\n\tuserId={}\n\temail={}", saved.id, saved.email)
        return saved
    }

    @PreAuthorize("hasRole('ADMIN')")
    fun updateUser(id: UUID, updateDTO: UpdateUserDTO): User {
        logger.debug("\n\t[DEBUG] [user_service][update] Updating user\n\tuserId={}\n\tupdateDTO={}", id, updateDTO)

        updateDTO.fullName?.let {
            if (it.isBlank()) {
                logger.warn(
                    "\n\t[WARNING] [user_service][update] Validation failed: fullName blank when provided\n\tuserId={}",
                    id
                )
                throw BadRequestException("fullName must not be blank when provided")
            }
        }
        updateDTO.email?.let {
            val emailRegex = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$")
            if (!emailRegex.matches(it)) {
                logger.warn(
                    "\n\t[WARNING] [user_service][update] Validation failed: email invalid\n\tuserId={}\n\temail={}",
                    id,
                    it
                )
                throw BadRequestException("email is invalid")
            }
        }
        updateDTO.username?.let { validateUsername(it) }
        updateDTO.organization?.let {
            if (it.isBlank()) {
                logger.warn("\n\t[WARNING] [user_service][update] Validation failed: organization blank\n\tuserId={}", id)
                throw BadRequestException("organization must not be blank")
            }
        }
        updateDTO.password?.let {
            if (it.isBlank() || it.length < 6) {
                logger.warn("\n\t[WARNING] [user_service][update] Validation failed: password too short\n\tuserId={}", id)
                throw BadRequestException("password must be at least 6 characters")
            }
        }
        updateDTO.storageQuota?.let {
            if (it < 0) {
                logger.warn(
                    "\n\t[WARNING] [user_service][update] Validation failed: storageQuota < 0\n\tuserId={}\n\tstorageQuota={}",
                    id,
                    it
                )
                throw BadRequestException("storageQuota must be >= 0")
            }
        }

        val existing = getUserByIdOrThrow(id)
        val originalUsername = existing.username
        var keycloakUsername = originalUsername

        if (updateDTO.role != null && updateDTO.role != existing.role && getCurrentUserId() == id) {
            throw BadRequestException("You cannot edit your own role")
        }

        updateDTO.username?.let { newUsername ->
            if (newUsername != existing.username) {
                try {
                    val updated = keycloakAdminService.updateUserUsername(originalUsername, newUsername)
                    if (updated) {
                        keycloakUsername = newUsername
                        logger.info("\n\t[INFO] [user_service][update] Username updated in Keycloak\n\tuserId={}\n\toldUsername={}\n\tnewUsername={}", id, originalUsername, newUsername)
                    } else {
                        logger.warn("\n\t[WARNING] [user_service][update] User not found in Keycloak, skipping username update\n\tuserId={}", id)
                    }
                } catch (e: Exception) {
                    logger.error("\n\t[ERROR] [user_service][update] Failed to update username in Keycloak", e)
                    throw BadRequestException("Failed to update username in Keycloak: ${e.message}")
                }
            }
        }
        
        // Update email in Keycloak if provided and changed
        updateDTO.email?.let { newEmail ->
            if (newEmail != existing.email) {
                try {
                    val updated = keycloakAdminService.updateUserEmail(keycloakUsername, newEmail)
                    if (updated) {
                        logger.info("\n\t[INFO] [user_service][update] Email updated in Keycloak\n\tuserId={}\n\toldEmail={}\n\tnewEmail={}", id, existing.email, newEmail)
                    } else {
                        logger.warn("\n\t[WARNING] [user_service][update] User not found in Keycloak, skipping email update\n\tuserId={}", id)
                    }
                } catch (e: Exception) {
                    logger.error("\n\t[ERROR] [user_service][update] Failed to update email in Keycloak", e)
                    throw BadRequestException("Failed to update email in Keycloak: ${e.message}")
                }
            }
        }
        
        // Update password in Keycloak if provided
        updateDTO.password?.let { newPassword ->
            try {
                val updated = keycloakAdminService.updateUserPassword(keycloakUsername, newPassword)
                if (updated) {
                    logger.info("\n\t[INFO] [user_service][update] Password updated in Keycloak\n\tuserId={}\n\tusername={}", id, keycloakUsername)
                } else {
                    logger.warn("\n\t[WARNING] [user_service][update] User not found in Keycloak, skipping password update\n\tuserId={}", id)
                }
            } catch (e: Exception) {
                logger.error("\n\t[ERROR] [user_service][update] Failed to update password in Keycloak", e)
                throw BadRequestException("Failed to update password in Keycloak: ${e.message}")
            }
        }
        
        // Update role in Keycloak if provided and changed
        updateDTO.role?.let { newRole ->
            if (newRole != existing.role) {
                try {
                    val updated = keycloakAdminService.updateUserRole(keycloakUsername, newRole.name)
                    if (updated) {
                        logger.info("\n\t[INFO] [user_service][update] Role updated in Keycloak\n\tuserId={}\n\tusername={}\n\tnewRole={}", id, keycloakUsername, newRole)
                    } else {
                        logger.warn("\n\t[WARNING] [user_service][update] User not found in Keycloak, skipping role update\n\tuserId={}", id)
                    }
                } catch (e: Exception) {
                    logger.error("\n\t[ERROR] [user_service][update] Failed to update role in Keycloak", e)
                    throw BadRequestException("Failed to update role in Keycloak: ${e.message}")
                }
            }
        }
        
        updateDTO.applyTo(existing)
        val saved = userRepository.save(existing)
        logger.info("\n\t[INFO] [user_service][update] User updated\n\tuserId={}\n\temail={}", id, saved.email)
        return saved
    }

    @PreAuthorize("hasRole('ADMIN')")
    fun softDeleteUserOrThrow(id: UUID) {
        logger.debug("\n\t[DEBUG] [user_service][soft_delete] Soft deleting user and removing from Keycloak\n\tuserId={}", id)
        val user = getUserByIdOrThrow(id)
        
        // Delete user from Keycloak
        val username = user.username
        try {
            val deleted = keycloakAdminService.deleteUser(username)
            if (deleted) {
                logger.info("\n\t[INFO] [user_service][soft_delete] User deleted from Keycloak\n\tuserId={}\n\tusername={}", id, username)
            } else {
                logger.warn("\n\t[WARNING] [user_service][soft_delete] User not found in Keycloak\n\tuserId={}\n\tusername={}", id, username)
            }
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [user_service][soft_delete] Failed to delete user from Keycloak\n\tuserId={}\n\tusername={}", id, username, e)
            throw BadRequestException("Failed to delete user from Keycloak: ${e.message}")
        }
        
        // Soft delete in local database
        user.deleted = true
        userRepository.save(user)
        logger.info("\n\t[INFO] [user_service][soft_delete] User soft-deleted in local database\n\tuserId={}", id)
    }

    private fun getCurrentUserId(): UUID? {
        val principal = SecurityContextHolder.getContext().authentication?.principal
        val subject = when (principal) {
            is Jwt -> principal.subject
            is org.springframework.security.core.userdetails.UserDetails -> principal.username
            else -> null
        }
        return runCatching { UUID.fromString(subject) }.getOrNull()
    }

    private fun validateUsername(username: String) {
        if (username.isBlank()) {
            logger.warn("\n\t[WARNING] [user_service] Validation failed: username blank")
            throw BadRequestException("username must not be blank")
        }
        if (!Regex("^[A-Za-z0-9._-]+$").matches(username)) {
            logger.warn("\n\t[WARNING] [user_service] Validation failed: username invalid\n\tusername={}", username)
            throw BadRequestException("username can only contain letters, numbers, dots, hyphens, and underscores")
        }
    }
}
