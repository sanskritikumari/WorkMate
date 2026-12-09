package com.workmate.app.data

import com.workmate.app.core.database.AnnouncementDao
import com.workmate.app.core.database.AnnouncementEntity
import com.workmate.app.core.model.Announcement
import com.workmate.app.core.network.WorkMateApi
import com.workmate.app.core.network.apiCall
import com.workmate.app.core.network.toModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AnnouncementRepository @Inject constructor(private val api: WorkMateApi, private val dao: AnnouncementDao) {
    fun observeAll(): Flow<List<Pair<Announcement, Boolean>>> = dao.observeAll().map { l -> l.map { it.toModel() to it.read } }
    fun observeUnread(): Flow<Int> = dao.observeUnread()
    suspend fun get(id: String): Announcement? = dao.byId(id)?.toModel()
    suspend fun markRead(id: String) = dao.markRead(id)

    suspend fun refresh(): Result<Unit> = apiCall { api.announcements() }.map { list ->
        dao.replaceAll(list.map { it.toModel().let { a -> AnnouncementEntity(a.id, a.title, a.body, a.author, a.publishedAt.toEpochMilli(), a.pinned) } })
    }
}
