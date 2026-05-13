package com.tusuploaderservice.models

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Table
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "files_outbox_events")
class FilesOutboxEvents(
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    var id: UUID? = null,

    @Column(name = "aggregatetype", nullable = false)
    val aggregateType: String = "File",

    @Column(name = "aggregateid", nullable = false)
    val aggregateId: String = "",

    @Column(name = "type", nullable = false)
    val type: String = "FILE_UPLOADED",

    @Column(name = "payload", columnDefinition = "jsonb")
    @JdbcTypeCode(SqlTypes.JSON)
    val payload: String = "",

    @CreationTimestamp
    @Column(name = "createdat", nullable = false, updatable = false)
    val createdAt: Instant = Instant.now(),
)