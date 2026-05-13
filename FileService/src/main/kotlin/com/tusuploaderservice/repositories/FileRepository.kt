package com.tusuploaderservice.repositories

import com.tusuploaderservice.models.File
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.JpaSpecificationExecutor
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface FileRepository: JpaRepository<File, UUID>, JpaSpecificationExecutor<File>