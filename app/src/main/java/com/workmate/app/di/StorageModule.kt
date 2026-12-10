package com.workmate.app.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.workmate.app.core.database.AnnouncementDao
import com.workmate.app.core.database.AttendanceDao
import com.workmate.app.core.database.ExpenseDao
import com.workmate.app.core.database.PersonDao
import com.workmate.app.core.database.RegularizationDao
import com.workmate.app.core.database.BalanceDao
import com.workmate.app.core.database.LeaveDao
import com.workmate.app.core.database.WorkMateDatabase
import com.workmate.app.core.security.KeystoreTokenCipher
import com.workmate.app.core.security.TokenCipher
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

/** Everything that touches disk or the Keystore. Tests replace this module with in-memory versions. */
@Module
@InstallIn(SingletonComponent::class)
object StorageModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): WorkMateDatabase =
        Room.databaseBuilder(context, WorkMateDatabase::class.java, "workmate.db")
            .addMigrations(WorkMateDatabase.MIGRATION_1_2)
            .build()

    @Provides fun attendanceDao(db: WorkMateDatabase): AttendanceDao = db.attendanceDao()
    @Provides fun leaveDao(db: WorkMateDatabase): LeaveDao = db.leaveDao()
    @Provides fun balanceDao(db: WorkMateDatabase): BalanceDao = db.balanceDao()
    @Provides fun announcementDao(db: WorkMateDatabase): AnnouncementDao = db.announcementDao()
    @Provides fun regularizationDao(db: WorkMateDatabase): RegularizationDao = db.regularizationDao()
    @Provides fun expenseDao(db: WorkMateDatabase): ExpenseDao = db.expenseDao()
    @Provides fun personDao(db: WorkMateDatabase): PersonDao = db.personDao()

    @Provides @Singleton
    fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        produceFile = { context.preferencesDataStoreFile("workmate_session") }
    )

    @Provides @Singleton
    fun tokenCipher(): TokenCipher = KeystoreTokenCipher()
}
