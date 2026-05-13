package com.tusuploaderservice.repositories

import com.tusuploaderservice.models.FilesOutboxEvents
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface FilesOutboxEventsRepository: JpaRepository<FilesOutboxEvents, UUID>