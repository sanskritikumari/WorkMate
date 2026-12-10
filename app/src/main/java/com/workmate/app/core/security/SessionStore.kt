package com.workmate.app.core.security

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.workmate.app.core.model.OfficeConfig
import com.workmate.app.core.model.User
import com.workmate.app.core.network.OfficeConfigDto
import com.workmate.app.core.network.UserDto
import com.workmate.app.core.network.toDto
import com.workmate.app.core.network.toModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppSettings(val biometricLock: Boolean = false, val theme: ThemeMode = ThemeMode.SYSTEM, val lastSync: Instant? = null)

data class Session(val token: String, val user: User, val refreshToken: String = "")

/**
 * The signed-in session and app settings, in DataStore. The token is stored ENCRYPTED (Keystore AES-GCM);
 * a copy is kept in memory because OkHttp's interceptor needs it synchronously.
 */
@Singleton
class SessionStore @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val cipher: TokenCipher,
    private val json: Json
) {
    private val keyToken = stringPreferencesKey("token_enc")
    private val keyRefresh = stringPreferencesKey("refresh_enc")
    private val keyUser = stringPreferencesKey("user")
    private val keyConfig = stringPreferencesKey("office_config")
    private val keyBiometric = booleanPreferencesKey("biometric_lock")
    private val keyTheme = stringPreferencesKey("theme")
    private val keyLastSync = longPreferencesKey("last_sync")

    private val _session = MutableStateFlow<Session?>(null)
    val session: StateFlow<Session?> = _session.asStateFlow()

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val _unauthorized = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Emits when the server answered 401: the app signs out. */
    val unauthorized: SharedFlow<Unit> = _unauthorized

    val settings: Flow<AppSettings> = dataStore.data.map { p ->
        AppSettings(
            biometricLock = p[keyBiometric] ?: false,
            theme = p[keyTheme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            lastSync = p[keyLastSync]?.let(Instant::ofEpochMilli)
        )
    }

    val officeConfig: Flow<OfficeConfig?> = dataStore.data.map { p ->
        p[keyConfig]?.let { runCatching { json.decodeFromString<OfficeConfigDto>(it).toModel() }.getOrNull() }
    }

    fun cachedToken(): String? = _session.value?.token
    fun currentUser(): User? = _session.value?.user

    /** Reads the stored session once at start-up. A token that cannot be decrypted means "signed out". */
    suspend fun load() {
        val p = dataStore.data.first()
        val token = p[keyToken]?.let { runCatching { cipher.decrypt(it) }.getOrNull() }
        val user = p[keyUser]?.let { runCatching { json.decodeFromString<UserDto>(it).toModel() }.getOrNull() }
        val refresh = p[keyRefresh]?.let { runCatching { cipher.decrypt(it) }.getOrNull() }.orEmpty()
        _session.value = if (token != null && user != null) Session(token, user, refresh) else null
        _loaded.value = true
    }

    suspend fun ensureLoaded() { if (!_loaded.value) load() }

    suspend fun save(token: String, user: User, refreshToken: String = "") {
        dataStore.edit {
            it[keyToken] = cipher.encrypt(token)
            it[keyRefresh] = cipher.encrypt(refreshToken)
            it[keyUser] = json.encodeToString(UserDto.serializer(), user.toDto())
        }
        _session.value = Session(token, user, refreshToken)
    }

    /** After a refresh: both tokens are replaced (the old refresh token is now invalid). */
    suspend fun updateTokens(token: String, refreshToken: String) {
        val current = _session.value ?: return
        dataStore.edit {
            it[keyToken] = cipher.encrypt(token)
            it[keyRefresh] = cipher.encrypt(refreshToken)
        }
        _session.value = current.copy(token = token, refreshToken = refreshToken)
    }

    fun cachedRefreshToken(): String? = _session.value?.refreshToken?.takeIf { it.isNotEmpty() }

    suspend fun saveConfig(dto: OfficeConfigDto) {
        dataStore.edit { it[keyConfig] = json.encodeToString(OfficeConfigDto.serializer(), dto) }
    }

    suspend fun clear() {
        dataStore.edit { it.remove(keyToken); it.remove(keyRefresh); it.remove(keyUser); it.remove(keyConfig); it.remove(keyLastSync) }
        _session.value = null
    }

    fun onUnauthorized() { _unauthorized.tryEmit(Unit) }

    suspend fun setBiometricLock(enabled: Boolean) = dataStore.edit { it[keyBiometric] = enabled }.let { }
    suspend fun setTheme(theme: ThemeMode) = dataStore.edit { it[keyTheme] = theme.name }.let { }
    suspend fun setLastSync(at: Instant) = dataStore.edit { it[keyLastSync] = at.toEpochMilli() }.let { }
}
