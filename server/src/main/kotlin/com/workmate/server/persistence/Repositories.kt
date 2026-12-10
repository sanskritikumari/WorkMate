package com.workmate.server.persistence

import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import java.time.LocalDate

interface UserRepository : JpaRepository<UserEntity, String>
interface HolidayRepository : JpaRepository<HolidayEntity, LocalDate>
interface AnnouncementRepository : JpaRepository<AnnouncementEntity, String>

interface AttendanceRepository : JpaRepository<AttendanceEntity, Long> {
    fun findByUserId(userId: String): List<AttendanceEntity>
    fun findByUserIdAndDay(userId: String, day: LocalDate): AttendanceEntity?
}

interface LeaveRequestRepository : JpaRepository<LeaveRequestEntity, String> {
    fun findByEmployeeIdIn(ids: Collection<String>): List<LeaveRequestEntity>
}

interface RegularizationRepository : JpaRepository<RegularizationEntity, String> {
    fun findByEmployeeIdIn(ids: Collection<String>): List<RegularizationEntity>
}

interface ExpenseRepository : JpaRepository<ExpenseEntity, String> {
    fun findByEmployeeIdIn(ids: Collection<String>): List<ExpenseEntity>
}

interface ReceiptRepository : JpaRepository<ReceiptEntity, String>

interface RefreshTokenRepository : JpaRepository<RefreshTokenEntity, String> {
    @Modifying @Query("delete from RefreshTokenEntity r where r.family = :family")
    fun deleteByFamily(family: String)
}
