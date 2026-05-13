package com.tusuploaderservice.models

import jakarta.persistence.CascadeType
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.ForeignKey
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.Lob
import jakarta.persistence.ManyToOne
import jakarta.persistence.OneToMany
import jakarta.persistence.OneToOne
import jakarta.persistence.OrderBy
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.UpdateTimestamp
import java.util.UUID
import java.time.Instant

@Entity
@Table(name = "files")
class File(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    var id: UUID? = null,

    @Column(name = "owner_id", nullable = false)
    var ownerId: String = "",

    @Column(name = "department")
    var department: String? = null,

    @Column(name = "organization")
    var organization: String? = null,

    @OneToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "current_version_id", unique = true, foreignKey = ForeignKey(name = "fk_files_current_version"))
    var currentVersion: FileVersion? = null,

    // Optional cache of latest filename for quick access

    @Column(name = "latest_filename")
    var latestFilename: String? = null,

    @Column(name = "latest_checksum")
    var latestChecksum: String? = null,

    @Column(name = "latest_content_type")
    var latestContentType: String? = null,

    @Column(name = "latest_size")
    var latestSize: Long? = null,

    @Lob
    @Column(name = "sharing_rules_json", columnDefinition = "TEXT")
    var sharingRulesJson: String? = null,

    @OneToMany(mappedBy = "file", cascade = [CascadeType.ALL], orphanRemoval = true)
    @OrderBy("versionNumber DESC")
    var versions: MutableList<FileVersion> = mutableListOf(),

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    var createdAt: Instant = Instant.now(),

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    var updatedAt: Instant = Instant.now(),
    
    @Column(name = "deleted", nullable = false)
    var deleted: Boolean = false
)
