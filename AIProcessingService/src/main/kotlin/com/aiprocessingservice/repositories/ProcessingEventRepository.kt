package com.aiprocessingservice.repositories

import com.aiprocessingservice.models.EventType
import com.aiprocessingservice.models.ProcessingEvent
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.JpaSpecificationExecutor
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.time.Instant
import java.util.UUID

@Repository
interface ProcessingEventRepository : JpaRepository<ProcessingEvent, UUID>, JpaSpecificationExecutor<ProcessingEvent> {

    // tutti gli eventi di un file (ordinati per data)
    fun findByFileIdOrderByCreatedAtDesc(fileId: UUID): List<ProcessingEvent>

    // tutti gli eventi di una specifica versione di un file (ordinati per data)
    fun findByFileVersionIdOrderByCreatedAtDesc(fileVersionId: UUID): List<ProcessingEvent>

    // Stats: conto eventi per eventType (da una certa data in poi)
    @Query("""
        SELECT pe.eventType, COUNT(pe)
        FROM ProcessingEvent pe
        WHERE pe.createdAt >= :since
        GROUP BY pe.eventType
    """)
    fun countByEventTypeSince(@Param("since") since: Instant): List<Array<Any>>

    // Stats: durata media del processing per tipo evento (da una certa data in poi)
    @Query("""
        SELECT AVG(pe.durationMs)
        FROM ProcessingEvent pe
        WHERE pe.eventType = :eventType
        AND pe.durationMs IS NOT NULL
        AND pe.createdAt >= :since
    """)
    fun avgProcessingDurationByEventType(@Param("eventType") eventType: EventType, @Param("since") since: Instant): Double?
}