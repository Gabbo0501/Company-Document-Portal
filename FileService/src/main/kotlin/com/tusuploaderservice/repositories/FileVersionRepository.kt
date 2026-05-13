package com.tusuploaderservice.repositories

import com.tusuploaderservice.models.FileVersion
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface FileVersionRepository: JpaRepository<FileVersion, UUID>