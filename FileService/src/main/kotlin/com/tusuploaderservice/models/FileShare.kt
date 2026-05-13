package com.tusuploaderservice.models

import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import java.time.Instant
import java.util.UUID

enum class Permission {
    READ,
    WRITE
}

@Entity
@Table(
    name = "file_shares",
    /* vincolo di unicità per evitare duplicati di condivisione */
    uniqueConstraints = [
        UniqueConstraint(
            name = "uk_file_shares_file_user",
            columnNames = ["file_id", "shared_with"]
        )
    ]
)
class FileShare(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    var id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "file_id", nullable = false, foreignKey = ForeignKey(name = "fk_file_shares_file"))
    var file: File? = null,

    @Column(name = "shared_with", nullable = false)
    var sharedWith: String = "",

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var permission: Permission = Permission.READ,

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: Instant = Instant.now(),

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.now()
)
