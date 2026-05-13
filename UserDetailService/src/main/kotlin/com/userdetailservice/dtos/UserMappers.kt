package com.userdetailservice.dtos

import com.userdetailservice.models.User

fun User.toDTO(): UserDTO = UserDTO(
    id = this.id!!,
    fullName = this.fullName,
    email = this.email,
    username = this.username,
    organization = this.organization,
    role = this.role,
    department = this.department,
    storageQuota = this.storageQuota,
    notes = this.notes,
    createdAt = this.createdAt,
    updatedAt = this.updatedAt
)

fun CreateUserDTO.toEntity(): User = User(
    fullName = this.fullName,
    email = this.email,
    username = this.username,
    organization = this.organization,
    role = this.role,
    department = this.department,
    storageQuota = this.storageQuota,
    notes = this.notes
)

fun UpdateUserDTO.applyTo(user: User): User {
    this.fullName?.let { user.fullName = it }
    this.email?.let { user.email = it }
    this.username?.let { user.username = it }
    this.organization?.let { user.organization = it }
    this.role?.let { user.role = it }
    this.department?.let { user.department = it }
    this.storageQuota?.let { user.storageQuota = it }
    this.notes?.let { user.notes = it }
    user.updatedAt = java.time.Instant.now()
    return user
}
