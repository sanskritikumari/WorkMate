package com.workmate.app.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.room.Room
import com.workmate.app.core.database.AnnouncementDao
import com.workmate.app.core.database.AttendanceDao
import com.workmate.app.core.database.BalanceDao
import com.workmate.app.core.database.LeaveDao
import com.workmate.app.core.database.WorkMateDatabase
import com.workmate.app.core.model.LeaveRequest
import com.workmate.app.core.notify.Notifier
import com.workmate.app.core.security.TokenCipher
import com.workmate.app.core.util.TimeProvider
import com.workmate.app.util.TestTime
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import dagger.multibindings.Multibinds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.Interceptor
import java.io.File
import java.util.Collections
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** In-memory database, a fresh DataStore file per test, and a fake cipher (Robolectric has no Android Keystore). */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [StorageModule::class])
object TestStorageModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): WorkMateDatabase =
        Room.inMemoryDatabaseBuilder(context, WorkMateDatabase::class.java).allowMainThreadQueries().build()

    @Provides fun attendanceDao(db: WorkMateDatabase): AttendanceDao = db.attendanceDao()
    @Provides fun leaveDao(db: WorkMateDatabase): LeaveDao = db.leaveDao()
    @Provides fun balanceDao(db: WorkMateDatabase): BalanceDao = db.balanceDao()
    @Provides fun announcementDao(db: WorkMateDatabase): AnnouncementDao = db.announcementDao()
    @Provides fun regularizationDao(db: WorkMateDatabase): com.workmate.app.core.database.RegularizationDao = db.regularizationDao()
    @Provides fun expenseDao(db: WorkMateDatabase): com.workmate.app.core.database.ExpenseDao = db.expenseDao()
    @Provides fun personDao(db: WorkMateDatabase): com.workmate.app.core.database.PersonDao = db.personDao()

    @Provides @Singleton
    fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        produceFile = { File(context.cacheDir, "test-${UUID.randomUUID()}.preferences_pb") }
    )

    @Provides @Singleton
    fun tokenCipher(): TokenCipher = object : TokenCipher {
        override fun encrypt(plain: String) = "enc:" + plain.reversed()
        override fun decrypt(encoded: String) = encoded.removePrefix("enc:").reversed()
    }
}

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [TimeModule::class])
object TestTimeModule {
    @Provides @Singleton fun testTime(): TestTime = TestTime()
    @Provides fun time(t: TestTime): TimeProvider = t
}

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [AppBindings::class])
abstract class TestBindings {
    @Binds abstract fun notifier(impl: RecordingNotifier): Notifier
    @Multibinds @BackendInterceptors abstract fun backendInterceptors(): Set<Interceptor>
}

/** Records what would have been shown as notifications. */
@Singleton
class RecordingNotifier @Inject constructor() : Notifier {
    val decided: MutableList<LeaveRequest> = Collections.synchronizedList(mutableListOf())
    val conflicts: MutableList<String> = Collections.synchronizedList(mutableListOf())
    var reminders = 0
    val decidedRegularizations: MutableList<com.workmate.app.core.model.RegularizationRequest> = Collections.synchronizedList(mutableListOf())
    val decidedExpenses: MutableList<com.workmate.app.core.model.ExpenseClaim> = Collections.synchronizedList(mutableListOf())
    override fun leaveDecided(request: LeaveRequest) { decided += request }
    override fun regularizationDecided(request: com.workmate.app.core.model.RegularizationRequest) { decidedRegularizations += request }
    override fun expenseDecided(claim: com.workmate.app.core.model.ExpenseClaim) { decidedExpenses += claim }
    override fun checkInReminder() { reminders++ }
    override fun syncConflict(message: String) { conflicts += message }
}
