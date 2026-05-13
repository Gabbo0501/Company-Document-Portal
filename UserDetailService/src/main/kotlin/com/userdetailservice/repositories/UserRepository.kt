package com.userdetailservice.repositories

import com.userdetailservice.models.User
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import java.util.UUID

interface UserRepository : JpaRepository<User, UUID> {
    fun findAllByDeletedFalse(pageable: Pageable): Page<User>
    
    fun countByDeletedFalse(): Long

    @Query("SELECT u FROM User u WHERE (u.fullName = :fullName OR u.email = :email OR u.username = :username)")
    fun findByFullNameOrEmailOrUsername(
        @Param("fullName") fullName: String,
        @Param("email") email: String,
        @Param("username") username: String,
    ): List<User>

    @Query("SELECT u FROM User u WHERE (u.fullName = :fullName OR u.email = :email)")
    fun findByFullNameOrEmail(@Param("fullName") fullName: String, @Param("email") email: String): List<User>
}
