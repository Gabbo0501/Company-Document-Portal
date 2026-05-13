package com.tusuploaderservice.repositories

import com.tusuploaderservice.models.Upload
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.JpaSpecificationExecutor
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface UploadRepository: JpaRepository<Upload, UUID>, JpaSpecificationExecutor<Upload>