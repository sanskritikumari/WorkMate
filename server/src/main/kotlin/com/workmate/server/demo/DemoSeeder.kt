package com.workmate.server.demo

import com.workmate.app.core.util.TimeProvider
import com.workmate.app.server.DemoData
import com.workmate.server.config.WorkMateProperties
import com.workmate.server.persistence.JpaStore
import com.workmate.server.persistence.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationArguments
import org.springframework.boot.ApplicationRunner
import org.springframework.security.crypto.password.PasswordEncoder
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/**
 * With workmate.demo-data=true (the "dev" profile, or DEMO_DATA=true) an empty database is filled
 * with the same demo company as the app's demo build: E1001/E1002 (employees), M2001 (manager),
 * password demo123.
 */
@Component
class DemoSeeder(
    private val props: WorkMateProperties,
    private val users: UserRepository,
    private val store: JpaStore,
    private val time: TimeProvider,
    private val encoder: PasswordEncoder
) : ApplicationRunner {
    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional
    override fun run(args: ApplicationArguments) {
        if (!props.demoData || users.count() > 0) return
        val state = DemoData.seed(time, encoder.encode(DemoData.PASSWORD))
        // Managers first: users.manager_id is a foreign key
        val pending = state.users.toMutableList()
        val saved = mutableSetOf<String>()
        while (pending.isNotEmpty()) {
            val ready = pending.filter { it.managerId == null || it.managerId in saved }
            check(ready.isNotEmpty()) { "Cycle in the management chain" }
            ready.forEach { store.putUser(it); saved += it.id }
            pending -= ready.toSet()
        }
        users.flush()
        state.holidays.forEach(store::putHoliday)
        state.announcements.forEach(store::putAnnouncement)
        state.attendance.forEach { (userId, days) -> days.forEach { store.putAttendance(userId, it) } }
        state.leaves.forEach(store::putLeave)
        state.regularizations.forEach(store::putRegularization)
        state.expenses.forEach(store::putExpense)
        state.receipts.forEach { (id, jpeg) -> store.putReceipt(id, jpeg) }
        log.info("Demo data loaded: {} people, sign in with E1001 / E1002 / M2001 and password {}", state.users.size, DemoData.PASSWORD)
    }
}
