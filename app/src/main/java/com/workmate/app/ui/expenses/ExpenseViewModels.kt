package com.workmate.app.ui.expenses

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.workmate.app.R
import com.workmate.app.core.model.ExpenseCategory
import com.workmate.app.core.model.ExpenseClaim
import com.workmate.app.core.model.LeaveStatus
import com.workmate.app.core.receipts.ReceiptImages
import com.workmate.app.core.receipts.ReceiptScanner
import com.workmate.app.core.rules.ExpenseError
import com.workmate.app.core.rules.ExpenseInput
import com.workmate.app.core.rules.Money
import com.workmate.app.core.rules.ReceiptParser
import com.workmate.app.core.util.TimeProvider
import com.workmate.app.data.ExpenseRepository
import com.workmate.app.data.SyncCoordinator
import com.workmate.app.ui.components.MessageQueue
import com.workmate.app.ui.components.uiText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

data class ExpensesUiState(
    val claims: List<ExpenseClaim> = emptyList(),
    val pendingPaise: Long = 0,
    val approvedThisMonthPaise: Long = 0,
    val loaded: Boolean = false
)

@HiltViewModel
class ExpensesViewModel @Inject constructor(private val repo: ExpenseRepository, private val time: TimeProvider) : ViewModel() {
    val messages = MessageQueue()

    val state: StateFlow<ExpensesUiState> = repo.observeMine().map { claims ->
        val month = YearMonth.from(time.today())
        ExpensesUiState(
            claims = claims,
            pendingPaise = claims.filter { it.status == LeaveStatus.PENDING }.sumOf { it.amountPaise },
            approvedThisMonthPaise = claims.filter { it.status == LeaveStatus.APPROVED && YearMonth.from(it.date) == month }.sumOf { it.amountPaise },
            loaded = true
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExpensesUiState())

    fun retry(c: ExpenseClaim) = viewModelScope.launch { repo.retry(c.id) }
    fun discard(c: ExpenseClaim) = viewModelScope.launch { repo.discard(c.id); messages.send(R.string.msg_removed) }
}

/** Outcome of reading the receipt photo, shown under the receipt. */
sealed interface ScanResult {
    data object Reading : ScanResult
    data class Found(val paise: Long) : ScanResult
    data object NotFound : ScanResult
}

data class NewExpenseUiState(
    val category: ExpenseCategory = ExpenseCategory.TRAVEL,
    val amountText: String = "",
    val date: LocalDate,
    val description: String = "",
    val receipt: File? = null,
    val scan: ScanResult? = null,
    val errors: List<ExpenseError> = emptyList(),
    val showAllErrors: Boolean = false,
    val submitting: Boolean = false,
    val submitted: Boolean = false
) {
    val amountPaise get() = Money.parse(amountText) ?: 0L
    /** Only complain about fields the user has touched, until they try to submit. */
    val visibleErrors get() = errors.filter {
        showAllErrors || when (it) {
            ExpenseError.AmountNotPositive -> amountText.isNotEmpty()
            ExpenseError.DescriptionTooShort -> description.isNotEmpty()
            ExpenseError.ReceiptRequired -> amountText.isNotEmpty()
            else -> true
        }
    }
}

@HiltViewModel
class NewExpenseViewModel @Inject constructor(
    private val repo: ExpenseRepository,
    private val images: ReceiptImages,
    private val scanner: ReceiptScanner,
    private val sync: SyncCoordinator,
    time: TimeProvider
) : ViewModel() {
    val messages = MessageQueue()
    private val _state = MutableStateFlow(NewExpenseUiState(date = time.today()))
    val state: StateFlow<NewExpenseUiState> = _state.asStateFlow()

    init { revalidate() }

    fun setCategory(c: ExpenseCategory) = edit { it.copy(category = c) }
    fun setAmount(t: String) = edit { it.copy(amountText = t.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(12)) }
    fun setDate(d: LocalDate) = edit { it.copy(date = d) }
    fun setDescription(t: String) = edit { it.copy(description = t.take(200)) }
    fun removeReceipt() = edit { it.copy(receipt = null, scan = null) }

    /** A photo was taken or picked: shrink it, then read the total from it on the device. */
    fun onImage(uri: Uri) {
        _state.update { it.copy(scan = ScanResult.Reading) }
        viewModelScope.launch {
            val file = runCatching { images.prepare(uri) }.getOrElse { e -> messages.send(e.uiText()); _state.update { it.copy(scan = null) }; return@launch }
            _state.update { it.copy(receipt = file) }
            revalidate()
            val total = scanner.readText(file)?.let(ReceiptParser::extractTotalPaise)
            edit { s ->
                val fill = total != null && s.amountText.isBlank()
                s.copy(
                    scan = if (total != null) ScanResult.Found(total) else ScanResult.NotFound,
                    amountText = if (fill) Money.format(total!!).removePrefix("₹").replace(",", "") else s.amountText
                )
            }
        }
    }

    private fun edit(change: (NewExpenseUiState) -> NewExpenseUiState) { _state.update(change); revalidate() }

    private fun input(s: NewExpenseUiState) = ExpenseInput(s.category, s.amountPaise, s.date, s.description, s.receipt != null)

    private fun revalidate() = _state.update { it.copy(errors = repo.validate(input(it))) }

    fun submit() {
        val s = _state.value
        _state.update { it.copy(showAllErrors = true) }
        if (s.submitting || s.errors.isNotEmpty()) return
        _state.update { it.copy(submitting = true) }
        viewModelScope.launch {
            repo.apply(input(s), s.receipt)
                .onSuccess {
                    sync.requestSync()
                    messages.send(R.string.msg_claim_sent)
                    _state.update { it.copy(submitting = false, submitted = true) }
                }
                .onFailure { e -> messages.send(e.uiText()); _state.update { it.copy(submitting = false) } }
        }
    }
}
