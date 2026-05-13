package com.tusuploaderservice.models

import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import java.time.Instant
import java.util.*

enum class UploadStatus {
    PENDING,
    UPLOADING,
    COMPLETED,
    FAILED,
    // DELETED removed: soft-delete status no longer used
}

enum class MergeMode {
    SERVER_SIDE,
    CLIENT_SIDE
}

@Entity
@Table(name = "uploads")
class Upload(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    var id: UUID? = null,

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    var status: UploadStatus = UploadStatus.PENDING,

    @Enumerated(EnumType.STRING)
    @Column(name = "merge_mode", nullable = false)
    var mergeMode: MergeMode = MergeMode.SERVER_SIDE,

    @Column(nullable = false)
    var size: Long = 0L,

    @Column(nullable = false)
    var totalOffset: Long = 0L,

    // Metadata about the file being uploaded

    @Lob
    @Column(columnDefinition = "text")
    var metadata: String? = null,

    @Column(name = "meta_filename")
    var metaFileName: String? = null,

    @Column(name = "meta_content_type")
    var metaContentType: String? = null,

    @Column(name = "meta_checksum")
    var metaChecksum: String? = null,

    @Column(name = "temp_object_key")
    var tempObjectKey: String? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "target_file_id", foreignKey = ForeignKey(name = "fk_uploads_target_file"))
    var targetFile: File? = null,

    @Column(name = "owner_id", nullable = true)
    var ownerId: String? = null,

    @Column(name = "department", nullable = true)
    var department: String? = null,

    @Column(name = "organization", nullable = true)
    var organization: String? = null,

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: Instant = Instant.now(),

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.now(),

    @Column(name = "expires_at")
    var expiresAt: Instant? = null,
)
