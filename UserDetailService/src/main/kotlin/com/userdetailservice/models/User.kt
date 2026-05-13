package com.userdetailservice.models

import org.hibernate.annotations.Filter
import org.hibernate.annotations.FilterDef
import org.hibernate.annotations.ParamDef
import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import java.util.UUID
import java.time.Instant

@Entity
@Table(name = "users")
@FilterDef(name = "deletedFilter", parameters = [ParamDef(name = "isDeleted", type = Boolean::class)])
@Filter(name = "deletedFilter", condition = "deleted = :isDeleted")
data class User(
    @Id
    @Column(name = "id", columnDefinition = "uuid")
    var id: UUID? = null,
    @Column(nullable = false) var fullName: String,
    @Column(nullable = false, unique = true) var email: String,
    @Column(nullable = false, unique = true) var username: String = "",
    @Enumerated(EnumType.STRING) @Column(nullable = false)
    var role: Role,
    @Column(nullable = false)
    var organization: String = "",
    var department: String? = null,
    var storageQuota: Long? = null,
    var notes: String? = null,

    @CreationTimestamp @Column(nullable = false, updatable = false)
    val createdAt: Instant? = null,

    @UpdateTimestamp @Column(nullable = false)
    var updatedAt: Instant? = null,

    @Column(nullable = false)
    var deleted: Boolean = false
) {
    @PrePersist
    fun ensureId() {
        if (id == null) {
            id = UUID.randomUUID()
        }
    }
}

enum class Role {
    ADMIN,
    STAFF,
    MANAGER
}
