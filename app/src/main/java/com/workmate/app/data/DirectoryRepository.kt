package com.workmate.app.data

import com.workmate.app.core.database.PersonDao
import com.workmate.app.core.database.PersonEntity
import com.workmate.app.core.model.Person
import com.workmate.app.core.model.TeamLeave
import com.workmate.app.core.network.WorkMateApi
import com.workmate.app.core.network.apiCall
import com.workmate.app.core.network.toModel
import com.workmate.app.core.rules.DirectorySearch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.YearMonth
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Company directory, cached on the phone so it can be searched offline. */
@Singleton
class DirectoryRepository @Inject constructor(private val api: WorkMateApi, private val dao: PersonDao) {
    fun search(query: String): Flow<List<Person>> = dao.observeAll().map { l -> DirectorySearch.search(l.map { it.toModel() }, query) }
    fun observeCount(): Flow<Int> = dao.observeAll().map { it.size }

    suspend fun refresh(): Result<Unit> = apiCall { api.directory() }.map { l -> dao.replaceAll(l.map { PersonEntity.from(it.toModel()) }) }
}

/** Teammates' leave per month; kept in memory so revisiting a month works offline. */
@Singleton
class CalendarRepository @Inject constructor(private val api: WorkMateApi) {
    private val cache = ConcurrentHashMap<YearMonth, List<TeamLeave>>()

    fun cached(month: YearMonth): List<TeamLeave>? = cache[month]

    suspend fun teamLeaves(month: YearMonth): Result<List<TeamLeave>> =
        apiCall { api.teamCalendar(month.toString()) }
            .map { l -> l.map { it.toModel() }.also { cache[month] = it } }
            .recoverCatching { e -> cache[month] ?: throw e }

    fun clear() = cache.clear()
}
