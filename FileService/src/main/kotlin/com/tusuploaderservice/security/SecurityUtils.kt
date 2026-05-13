package com.tusuploaderservice.security

import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.access.AccessDeniedException
import org.springframework.security.core.userdetails.UserDetails
import org.springframework.security.oauth2.jwt.Jwt
import com.tusuploaderservice.services.UserDetailServiceClient
import org.slf4j.LoggerFactory
import java.util.UUID

private val logger = LoggerFactory.getLogger("SecurityUtils")

fun getCurrentUserId(): String {
    val authentication = SecurityContextHolder.getContext().authentication

    if (authentication == null || !authentication.isAuthenticated) {
        throw AccessDeniedException("Authentication required.")
    }

    val principal = authentication.principal

    if (principal is Jwt) {
        return principal.getClaimAsString("sub")
    }

    // Support @WithMockUser for testing
    if (principal is UserDetails) {
        return principal.username
    }

    throw AccessDeniedException("Authentication principal is not a valid JWT.")
}


fun getCurrentUserRoles(): List<String> {
    val authentication = SecurityContextHolder.getContext().authentication
    return authentication.authorities
    .map { it.authority.removePrefix("ROLE_").uppercase() }
        .toList()
}

fun getCurrentUserDepartment(userDetailServiceClient: UserDetailServiceClient): String? {
    val authentication = SecurityContextHolder.getContext().authentication

    if (authentication == null || !authentication.isAuthenticated) {
        logger.debug("[security] getCurrentUserDepartment: unauthenticated context, returning null")
        return null
    }

    return try {
        val userId = getCurrentUserId()
        logger.debug("[security] getCurrentUserDepartment: resolving department for userId={}", userId)
        val uuid = UUID.fromString(userId)
        val user = userDetailServiceClient.getUserById(uuid)
        val dept = user?.department
        logger.debug("[security] getCurrentUserDepartment: resolved department={} for userId={}", dept, userId)
        dept
    } catch (ex: Exception) {
        logger.warn("[security] getCurrentUserDepartment: failed to resolve department: {}", ex.message)
        null
    }
}

fun getCurrentUserOrganization(userDetailServiceClient: UserDetailServiceClient): String? {
    val authentication = SecurityContextHolder.getContext().authentication

    if (authentication == null || !authentication.isAuthenticated) {
        logger.debug("[security] getCurrentUserOrganization: unauthenticated context, returning null")
        return null
    }

    return try {
        val userId = getCurrentUserId()
        logger.debug("[security] getCurrentUserOrganization: resolving organization for userId={}", userId)
        val uuid = UUID.fromString(userId)
        val user = userDetailServiceClient.getUserById(uuid)
        val organization = user?.organization
        logger.debug("[security] getCurrentUserOrganization: resolved organization={} for userId={}", organization, userId)
        organization
    } catch (ex: Exception) {
        logger.warn("[security] getCurrentUserOrganization: failed to resolve organization: {}", ex.message)
        null
    }
}
