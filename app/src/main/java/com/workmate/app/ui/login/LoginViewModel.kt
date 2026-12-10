package com.workmate.app.ui.login

import com.workmate.app.ui.components.uiText
import com.workmate.app.ui.components.UiText
import com.workmate.app.R
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workmate.app.BuildConfig
import com.workmate.app.data.AuthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DemoAccount(val id: String, val name: String, val manager: Boolean)

data class LoginUiState(
    val employeeId: String = "",
    val password: String = "",
    val loading: Boolean = false,
    val error: UiText? = null,
    val demoAccounts: List<DemoAccount> = emptyList()
)

@HiltViewModel
class LoginViewModel @Inject constructor(private val auth: AuthRepository) : ViewModel() {
    private val _state = MutableStateFlow(
        LoginUiState(
            demoAccounts = if (BuildConfig.DEMO_MODE) listOf(
                DemoAccount("E1001", "Asha Verma", false),
                DemoAccount("E1002", "Rahul Mehta", false),
                DemoAccount("M2001", "Priya Nair", true)
            ) else emptyList()
        )
    )
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch { auth.messages.collect { _state.update { it.copy(error = UiText.Res(R.string.error_session)) } } }
    }

    fun onIdChange(v: String) = _state.update { it.copy(employeeId = v.take(10), error = null) }
    fun onPasswordChange(v: String) = _state.update { it.copy(password = v, error = null) }
    fun useDemo(account: DemoAccount) = _state.update { it.copy(employeeId = account.id, password = "demo123", error = null) }

    fun login() {
        val s = _state.value
        if (s.loading) return
        _state.update { it.copy(loading = true, error = null) }
        viewModelScope.launch {
            auth.login(s.employeeId, s.password)
                .onSuccess { _state.update { it.copy(loading = false, password = "") } }
                .onFailure { e -> _state.update { it.copy(loading = false, error = e.uiText()) } }
        }
    }
}
