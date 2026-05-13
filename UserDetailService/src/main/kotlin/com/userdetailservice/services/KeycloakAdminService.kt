package com.userdetailservice.services

import org.keycloak.admin.client.Keycloak
import org.keycloak.representations.idm.CredentialRepresentation
import org.keycloak.representations.idm.UserRepresentation
import org.keycloak.representations.idm.RoleRepresentation
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import jakarta.ws.rs.core.Response

@Service
class KeycloakAdminService(
    private val keycloak: Keycloak
) {

    @Value("\${keycloak.admin.realm}")
    private lateinit var realm: String

    private val logger: Logger = LoggerFactory.getLogger(KeycloakAdminService::class.java)

    /**
     * Creates a user in Keycloak with the given credentials and assigns the specified role
     * @return Keycloak user ID if successful
     */
    fun createUser(username: String, email: String, password: String, firstName: String, lastName: String, role: String = "staff"): String? {
        logger.debug("\n\t[DEBUG] [keycloak_service][create_user] Creating Keycloak user\n\tusername={}\n\temail={}\n\trole={}", username, email, role)
        
        try {
            val realmResource = keycloak.realm(realm)
            val usersResource = realmResource.users()

            // Create user representation
            val user = UserRepresentation()
            user.username = username
            user.email = email
            user.firstName = firstName
            user.lastName = lastName
            user.isEnabled = true
            user.isEmailVerified = true

            // Create credential for password
            val credential = CredentialRepresentation()
            credential.type = CredentialRepresentation.PASSWORD
            credential.value = password
            credential.isTemporary = false
            user.credentials = listOf(credential)

            // Create user in Keycloak
            val response: Response = usersResource.create(user)
            
            return when (response.status) {
                201 -> {
                    // Extract user ID from location header
                    val location = response.location?.path ?: ""
                    val userId = location.substringAfterLast("/")
                    logger.info("\n\t[INFO] [keycloak_service][create_user] User created in Keycloak\n\tuserId={}\n\tusername={}", userId, username)
                    
                    // Assign role to user
                    try {
                        assignRoleToUser(userId, role.lowercase())
                    } catch (e: Exception) {
                        logger.warn("\n\t[WARNING] [keycloak_service][create_user] Failed to assign role, user created without role\n\tuserId={}\n\trole={}", userId, role, e)
                    }
                    
                    userId
                }
                409 -> {
                    logger.warn("\n\t[WARNING] [keycloak_service][create_user] User already exists in Keycloak\n\tusername={}", username)
                    null
                }
                else -> {
                    val errorMessage = response.readEntity(String::class.java)
                    logger.error("\n\t[ERROR] [keycloak_service][create_user] Failed to create user\n\tstatus={}\n\terror={}", response.status, errorMessage)
                    throw RuntimeException("Failed to create user in Keycloak: ${response.status} - $errorMessage")
                }
            }.also {
                response.close()
            }
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [keycloak_service][create_user] Exception creating user\n\tusername={}", username, e)
            throw RuntimeException("Failed to create user in Keycloak", e)
        }
    }

    /**
     * Assigns a realm role to a user
     */
    fun assignRoleToUser(userId: String, roleName: String) {
        logger.debug("\n\t[DEBUG] [keycloak_service][assign_role] Assigning role to user\n\tuserId={}\n\troleName={}", userId, roleName)
        
        try {
            val realmResource = keycloak.realm(realm)
            val usersResource = realmResource.users()
            val userResource = usersResource.get(userId)
            
            // Get the role from the realm
            val role: RoleRepresentation = realmResource.roles().get(roleName).toRepresentation()
            
            // Assign the role to the user
            userResource.roles().realmLevel().add(listOf(role))
            
            logger.info("\n\t[INFO] [keycloak_service][assign_role] Role assigned successfully\n\tuserId={}\n\troleName={}", userId, roleName)
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [keycloak_service][assign_role] Failed to assign role\n\tuserId={}\n\troleName={}", userId, roleName, e)
            throw RuntimeException("Failed to assign role to user in Keycloak", e)
        }
    }

    /**
     * Updates user role in Keycloak
     */
    fun updateUserRole(username: String, newRole: String): Boolean {
        logger.debug("\n\t[DEBUG] [keycloak_service][update_role] Updating role for user\n\tusername={}\n\tnewRole={}", username, newRole)
        
        try {
            val realmResource = keycloak.realm(realm)
            val usersResource = realmResource.users()

            // Find user by username
            val users = usersResource.search(username, true)
            if (users.isEmpty()) {
                logger.warn("\n\t[WARNING] [keycloak_service][update_role] User not found in Keycloak\n\tusername={}", username)
                return false
            }

            val keycloakUserId = users[0].id
            val userResource = usersResource.get(keycloakUserId)
            
            // Remove existing realm roles (staff, admin, manager)
            val existingRoles = userResource.roles().realmLevel().listEffective()
            val rolesToRemove = existingRoles.filter { it.name in listOf("staff", "admin", "manager") }
            if (rolesToRemove.isNotEmpty()) {
                userResource.roles().realmLevel().remove(rolesToRemove)
            }
            
            // Add the new role
            val newRoleRep: RoleRepresentation = realmResource.roles().get(newRole.lowercase()).toRepresentation()
            userResource.roles().realmLevel().add(listOf(newRoleRep))
            
            logger.info("\n\t[INFO] [keycloak_service][update_role] Role updated\n\tusername={}\n\tnewRole={}", username, newRole)
            return true
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [keycloak_service][update_role] Failed to update role\n\tusername={}", username, e)
            throw RuntimeException("Failed to update role in Keycloak", e)
        }
    }

    /**
     * Updates user password in Keycloak
     */
    fun updateUserPassword(username: String, newPassword: String): Boolean {
        logger.debug("\n\t[DEBUG] [keycloak_service][update_password] Updating password for user\n\tusername={}", username)
        
        try {
            val realmResource = keycloak.realm(realm)
            val usersResource = realmResource.users()

            // Find user by username
            val users = usersResource.search(username, true)
            if (users.isEmpty()) {
                logger.warn("\n\t[WARNING] [keycloak_service][update_password] User not found in Keycloak\n\tusername={}", username)
                return false
            }

            val keycloakUserId = users[0].id
            val userResource = usersResource.get(keycloakUserId)

            // Reset password
            val credential = CredentialRepresentation()
            credential.type = CredentialRepresentation.PASSWORD
            credential.value = newPassword
            credential.isTemporary = false

            userResource.resetPassword(credential)
            logger.info("\n\t[INFO] [keycloak_service][update_password] Password updated\n\tusername={}\n\tkeycloakId={}", username, keycloakUserId)
            return true
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [keycloak_service][update_password] Failed to update password\n\tusername={}", username, e)
            throw RuntimeException("Failed to update password in Keycloak", e)
        }
    }

    /**
     * Updates user email in Keycloak (username remains unchanged as editUsernameAllowed=false in realm)
     */
    fun updateUserEmail(oldUsername: String, newEmail: String): Boolean {
        logger.debug("\n\t[DEBUG] [keycloak_service][update_email] Updating email for user\n\toldUsername={}\n\tnewEmail={}", oldUsername, newEmail)
        
        try {
            val realmResource = keycloak.realm(realm)
            val usersResource = realmResource.users()

            // Find user by old username
            val users = usersResource.search(oldUsername, true)
            if (users.isEmpty()) {
                logger.warn("\n\t[WARNING] [keycloak_service][update_email] User not found in Keycloak\n\toldUsername={}", oldUsername)
                return false
            }

            val keycloakUserId = users[0].id
            val userResource = usersResource.get(keycloakUserId)
            
            // Update user representation - only email, username cannot be changed
            val userRep = userResource.toRepresentation()
            userRep.email = newEmail
            
            userResource.update(userRep)
            logger.info("\n\t[INFO] [keycloak_service][update_email] Email updated (username unchanged)\n\tusername={}\n\tnewEmail={}\n\tkeycloakId={}", oldUsername, newEmail, keycloakUserId)
            return true
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [keycloak_service][update_email] Failed to update email\n\toldUsername={}\n\terror={}", oldUsername, e.message, e)
            throw RuntimeException("Failed to update email in Keycloak: ${e.message}", e)
        }
    }

    /**
     * Updates user username in Keycloak.
     */
    fun updateUserUsername(oldUsername: String, newUsername: String): Boolean {
        logger.debug("\n\t[DEBUG] [keycloak_service][update_username] Updating username for user\n\toldUsername={}\n\tnewUsername={}", oldUsername, newUsername)

        try {
            val realmResource = keycloak.realm(realm)
            val usersResource = realmResource.users()

            val users = usersResource.search(oldUsername, true)
            if (users.isEmpty()) {
                logger.warn("\n\t[WARNING] [keycloak_service][update_username] User not found in Keycloak\n\toldUsername={}", oldUsername)
                return false
            }

            val keycloakUserId = users[0].id
            val userResource = usersResource.get(keycloakUserId)
            val userRep = userResource.toRepresentation()
            userRep.username = newUsername

            userResource.update(userRep)
            logger.info("\n\t[INFO] [keycloak_service][update_username] Username updated\n\toldUsername={}\n\tnewUsername={}\n\tkeycloakId={}", oldUsername, newUsername, keycloakUserId)
            return true
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [keycloak_service][update_username] Failed to update username\n\toldUsername={}\n\tnewUsername={}", oldUsername, newUsername, e)
            throw RuntimeException("Failed to update username in Keycloak", e)
        }
    }

    /**
     * Deletes a user from Keycloak
     */
    fun deleteUser(username: String): Boolean {
        logger.debug("\n\t[DEBUG] [keycloak_service][delete_user] Deleting user from Keycloak\n\tusername={}", username)
        
        try {
            val realmResource = keycloak.realm(realm)
            val usersResource = realmResource.users()

            // Find user by username
            val users = usersResource.search(username, true)
            if (users.isEmpty()) {
                logger.warn("\n\t[WARNING] [keycloak_service][delete_user] User not found in Keycloak\n\tusername={}", username)
                return false
            }

            val keycloakUserId = users[0].id
            usersResource.delete(keycloakUserId)
            logger.info("\n\t[INFO] [keycloak_service][delete_user] User deleted from Keycloak\n\tusername={}\n\tkeycloakId={}", username, keycloakUserId)
            return true
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [keycloak_service][delete_user] Failed to delete user\n\tusername={}", username, e)
            throw RuntimeException("Failed to delete user from Keycloak", e)
        }
    }

    /**
     * Checks if a user exists in Keycloak
     */
    fun userExists(username: String): Boolean {
        try {
            val realmResource = keycloak.realm(realm)
            val usersResource = realmResource.users()
            val users = usersResource.search(username, true)
            return users.isNotEmpty()
        } catch (e: Exception) {
            logger.error("\n\t[ERROR] [keycloak_service][user_exists] Failed to check user existence\n\tusername={}", username, e)
            return false
        }
    }
}
