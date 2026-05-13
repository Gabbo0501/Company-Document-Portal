package com.tusuploaderservice.repositories
import com.tusuploaderservice.models.DocumentEvent
import org.springframework.data.jpa.repository.JpaRepository
import java.util.UUID

interface DocumentEventRepository : JpaRepository<DocumentEvent, UUID> {
    // Il frontend vorrà gli eventi ordinati cronologicamente
    fun findByFileIdOrderByCreatedAtAsc(fileId: UUID): List<DocumentEvent>
}