package com.workmate.app.ui.expenses

import android.content.ActivityNotFoundException
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.workmate.app.R
import com.workmate.app.core.model.ExpenseCategory
import com.workmate.app.core.model.ExpenseClaim
import com.workmate.app.core.model.SyncState
import com.workmate.app.core.rules.ExpenseRules
import com.workmate.app.core.rules.Money
import com.workmate.app.ui.components.EmptyState
import com.workmate.app.ui.components.Format
import com.workmate.app.ui.components.LeaveStatusPill
import com.workmate.app.ui.components.LoadingButton
import com.workmate.app.ui.components.LocalSnackbar
import com.workmate.app.ui.components.SectionCard
import com.workmate.app.ui.components.ShowMessages
import com.workmate.app.ui.components.SyncPill
import com.workmate.app.ui.components.label
import com.workmate.app.ui.components.uiText
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpensesScreen(onBack: () -> Unit, onNew: () -> Unit, vm: ExpensesViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    ShowMessages(vm.messages.flow)
    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(stringResource(R.string.expenses_title)) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } })
        Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize().testTag("expense_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.claims.isNotEmpty()) item {
                    SectionCard(null, modifier = Modifier.testTag("expense_totals")) {
                        Text(stringResource(R.string.awaiting_approval_total, Money.format(state.pendingPaise)), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.approved_this_month, Money.format(state.approvedThisMonthPaise)), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                if (state.loaded && state.claims.isEmpty()) item {
                    EmptyState(Icons.Outlined.ReceiptLong, stringResource(R.string.expenses_empty_title), stringResource(R.string.expenses_empty_body))
                }
                items(state.claims, key = { it.id }) { ClaimCard(it, onRetry = { vm.retry(it) }, onDiscard = { vm.discard(it) }) }
            }
            ExtendedFloatingActionButton(onClick = onNew, icon = { Icon(Icons.Outlined.Add, null) }, text = { Text(stringResource(R.string.new_claim)) },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp).testTag("new_claim_fab"))
        }
    }
}

@Composable
private fun ClaimCard(c: ExpenseClaim, onRetry: () -> Unit, onDiscard: () -> Unit) {
    SectionCard(null, modifier = Modifier.testTag("claim_${c.id}")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${label(c.category)} · ${Money.format(c.amountPaise)}", style = MaterialTheme.typography.titleMedium)
                Text(Format.day(c.date), style = MaterialTheme.typography.bodyMedium)
            }
            LeaveStatusPill(c.status)
        }
        Text(c.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (c.hasReceipt) Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.AttachFile, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.receipt_attached), style = MaterialTheme.typography.bodySmall)
        }
        c.managerComment?.let { Text(stringResource(R.string.manager_said, it), style = MaterialTheme.typography.bodySmall) }
        SyncPill(c.syncState)
        if (c.syncState == SyncState.FAILED) {
            Text(stringResource(R.string.server_refused), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            Row { TextButton(onClick = onRetry) { Text(stringResource(R.string.try_again)) }; TextButton(onClick = onDiscard) { Text(stringResource(R.string.remove)) } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NewExpenseScreen(onDone: () -> Unit, vm: NewExpenseViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = LocalSnackbar.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var pickingDate by remember { mutableStateOf(false) }
    var cameraFile by rememberSaveable { mutableStateOf<String?>(null) }
    ShowMessages(vm.messages.flow)
    LaunchedEffect(state.submitted) { if (state.submitted) onDone() }

    val takePicture = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = cameraFile?.let(::File)
        if (ok && f != null && f.length() > 0) vm.onImage(Uri.fromFile(f))
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::onImage) }
    val openCamera = {
        val f = File(File(context.cacheDir, "camera").apply { mkdirs() }, "photo-${System.currentTimeMillis()}.jpg")
        cameraFile = f.absolutePath
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", f)
        try { takePicture.launch(uri) } catch (e: ActivityNotFoundException) {
            scope.launch { snackbar.showSnackbar(context.getString(R.string.camera_unavailable)) }
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopAppBar(title = { Text(stringResource(R.string.new_claim)) },
            navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).testTag("expense_form"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionCard(stringResource(R.string.category)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExpenseCategory.entries.forEach { c ->
                        FilterChip(selected = state.category == c, onClick = { vm.setCategory(c) }, label = { Text(label(c)) }, modifier = Modifier.testTag("cat_${c.name}"))
                    }
                }
                Text(stringResource(R.string.receipt_limit_hint, label(state.category), Money.format(state.category.limitPaise), Money.format(ExpenseRules.RECEIPT_REQUIRED_ABOVE_PAISE)),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SectionCard(stringResource(R.string.receipt), modifier = Modifier.testTag("receipt_card")) {
                val receipt = state.receipt
                if (receipt == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = openCamera, modifier = Modifier.weight(1f).testTag("take_photo")) {
                            Icon(Icons.Outlined.PhotoCamera, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.take_photo))
                        }
                        OutlinedButton(onClick = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            modifier = Modifier.weight(1f).testTag("choose_photo")) {
                            Icon(Icons.Outlined.PhotoLibrary, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.choose_photo))
                        }
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val bmp = remember(receipt) { BitmapFactory.decodeFile(receipt.absolutePath)?.asImageBitmap() }
                        bmp?.let { Image(it, null, Modifier.size(72.dp).padding(end = 12.dp), contentScale = ContentScale.Crop) }
                        Column(Modifier.weight(1f)) {
                            when (val s = state.scan) {
                                ScanResult.Reading -> Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp))
                                    Text(stringResource(R.string.reading_receipt), style = MaterialTheme.typography.bodyMedium)
                                }
                                is ScanResult.Found -> Text(stringResource(R.string.amount_read, Money.format(s.paise)), style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.testTag("scan_found"))
                                ScanResult.NotFound -> Text(stringResource(R.string.amount_not_found), style = MaterialTheme.typography.bodyMedium)
                                null -> Unit
                            }
                        }
                        IconButton(onClick = vm::removeReceipt) { Icon(Icons.Outlined.Close, stringResource(R.string.remove_receipt)) }
                    }
                }
            }
            OutlinedTextField(
                value = state.amountText, onValueChange = vm::setAmount, label = { Text(stringResource(R.string.amount)) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().testTag("amount_field")
            )
            OutlinedButton(onClick = { pickingDate = true }, modifier = Modifier.fillMaxWidth().testTag("expense_date")) {
                Icon(Icons.Outlined.CalendarMonth, null); Text("  " + Format.day(state.date))
            }
            OutlinedTextField(
                value = state.description, onValueChange = vm::setDescription, label = { Text(stringResource(R.string.description)) }, minLines = 2,
                modifier = Modifier.fillMaxWidth().testTag("description_field")
            )
            if (state.visibleErrors.isNotEmpty()) {
                Column(Modifier.testTag("expense_errors").semantics { liveRegion = LiveRegionMode.Polite }) {
                    state.visibleErrors.forEach { Text("• " + it.uiText().resolve(context), color = MaterialTheme.colorScheme.error) }
                }
            }
            Spacer(Modifier.height(4.dp))
            LoadingButton(stringResource(R.string.submit_claim), state.submitting, onClick = vm::submit, modifier = Modifier.fillMaxWidth().testTag("submit_claim"))
            Text(stringResource(R.string.offline_submit_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (pickingDate) {
        val ps = rememberDatePickerState(initialSelectedDateMillis = state.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    ps.selectedDateMillis?.let { vm.setDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                    pickingDate = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text(stringResource(R.string.cancel)) } }
        ) { DatePicker(state = ps) }
    }
}
