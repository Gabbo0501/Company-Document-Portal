package com.tusuploaderservice.models

import jakarta.persistence.*
import org.hibernate.annotations.CreationTimestamp
import java.time.Instant
import java.util.*

enum class AiProcessingStatus {
    PENDING,
    PROCESSING,
    COMPLETED,
    FAILED,
    UNSUPPORTED
}

enum class SensitivityLevel {
    PUBLIC,
    INTERNAL,
    CONFIDENTIAL,
    HIGHLY_CONFIDENTIAL
}

@Entity
@Table(
    name = "file_versions",
    uniqueConstraints = [
        UniqueConstraint(name = "uq_file_versions_file_version", columnNames = ["file_id", "version_number"])
    ]
)
class FileVersion(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    var id: UUID? = null,

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "file_id", nullable = false, foreignKey = ForeignKey(name = "fk_file_versions_file"))
    var file: File = File(),

    @Column(name = "version_number", nullable = false)
    var versionNumber: Long = 0,

    @Column(name = "size", nullable = false)
    var size: Long = 0,

    @Column(name = "checksum", nullable = false)
    var checksum: String = "",

    @Column(name = "content_type", nullable = false)
    var contentType: String = "application/octet-stream",

    @Column(name = "filename", nullable = false)
    var filename: String = "",

    @Column(name = "object_key", nullable = false, unique = true)
    var objectKey: String = "",

    @Column(name = "upload_date", nullable = false)
    var uploadDate: Instant = Instant.now(),

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: Instant? = null,

    // AI Metadata fields
    @Enumerated(EnumType.STRING)
    @Column(name = "ai_processing_status", nullable = false)
    var aiProcessingStatus: AiProcessingStatus = AiProcessingStatus.PENDING,

    @Lob
    @Column(name = "ai_summary", columnDefinition = "TEXT")
    var aiSummary: String? = null,

    @Column(name = "ai_tags")
    var aiTags: String? = null, // Stored as comma-separated values

    @Enumerated(EnumType.STRING)
    @Column(name = "ai_sensitivity")
    var aiSensitivity: SensitivityLevel? = null,

    @Column(name = "ai_processed_at")
    var aiProcessedAt: Instant? = null,

    @Column(name = "ai_error_message")
    var aiErrorMessage: String? = null,

    @Column(name = "ai_validation_accepted")
    var aiValidationAccepted: Boolean? = null,

    @Column(name = "ai_validation_feedback", columnDefinition = "TEXT")
    var aiValidationFeedback: String? = null,

    @Column(name = "ai_validated_at")
    var aiValidatedAt: Instant? = null,

    @Column(name = "ai_validated_by")
    var aiValidatedBy: String? = null,
)
