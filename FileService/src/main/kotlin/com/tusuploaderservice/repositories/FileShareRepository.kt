package com.tusuploaderservice.repositories

import com.tusuploaderservice.models.FileShare
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface FileShareRepository : JpaRepository<FileShare, UUID> {
    fun findByFileId(fileId: UUID): List<FileShare>
    fun findBySharedWith(userId: String): List<FileShare>
    fun findByFileIdAndSharedWith(fileId: UUID, userId: String): FileShare?
  
    @Modifying
    @Query("DELETE FROM FileShare fs WHERE fs.file.id = :fileId AND fs.id = :shareId")
    fun deleteByFileIdAndId(@Param("fileId") fileId: UUID, @Param("shareId") shareId: UUID): Int

}
