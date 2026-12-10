package com.workmate.app.ui.directory

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.PersonSearch
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.workmate.app.R
import com.workmate.app.core.model.Person
import com.workmate.app.data.DirectoryRepository
import com.workmate.app.ui.components.EmptyState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DirectoryUiState(val query: String = "", val people: List<Person> = emptyList(), val total: Int = 0)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
@HiltViewModel
class DirectoryViewModel @Inject constructor(private val repo: DirectoryRepository) : ViewModel() {
    val query = MutableStateFlow("")
    val state: StateFlow<DirectoryUiState> = combine(
        query, query.debounce(150).flatMapLatest { repo.search(it) }, repo.observeCount()
    ) { q, people, total -> DirectoryUiState(q, people, total) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DirectoryUiState())

    init { viewModelScope.launch { repo.refresh() } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DirectoryScreen(onBack: () -> Unit, vm: DirectoryViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    var selected by remember { mutableStateOf<Person?>(null) }

    Column(Modifier.fillMaxSize()) {
        TopAppBar(title = { Text(stringResource(R.string.directory_title)) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } })
        OutlinedTextField(
            value = query, onValueChange = { vm.query.value = it.take(40) }, singleLine = true,
            leadingIcon = { Icon(Icons.Outlined.Search, null) }, placeholder = { Text(stringResource(R.string.directory_search)) },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag("directory_search")
        )
        LazyColumn(Modifier.fillMaxSize().testTag("directory_list"), contentPadding = PaddingValues(16.dp)) {
            if (state.total == 0) item { EmptyState(Icons.Outlined.PersonSearch, stringResource(R.string.directory_title), stringResource(R.string.directory_offline)) }
            else if (state.people.isEmpty()) item { EmptyState(Icons.Outlined.PersonSearch, stringResource(R.string.directory_empty, query), "") }
            items(state.people, key = { it.id }) { p ->
                Row(
                    Modifier.fillMaxWidth().clickable { selected = p }.padding(vertical = 10.dp).semantics(mergeDescendants = true) {}.testTag("person_${p.id}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Avatar(p)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleMedium)
                        Text("${p.designation} · ${p.department}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(p.location, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider()
            }
        }
    }

    selected?.let { p -> ModalBottomSheet(onDismissRequest = { selected = null }) { PersonDetails(p) } }
}

@Composable
private fun Avatar(p: Person, size: Int = 44) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(size.dp)) {
        Box(contentAlignment = Alignment.Center) { Text(p.initials, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer) }
    }
}

@Composable
private fun PersonDetails(p: Person) {
    val context = LocalContext.current
    fun open(intent: Intent) = try { context.startActivity(intent) } catch (ignored: ActivityNotFoundException) { }
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp).testTag("person_sheet"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(p, 56)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(p.name, style = MaterialTheme.typography.titleLarge)
                Text("${p.designation} · ${p.id}", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Detail(stringResource(R.string.department), p.department)
        Detail(stringResource(R.string.location), p.location)
        p.managerName?.let { Detail(stringResource(R.string.reports_to), it) }
        Detail(stringResource(R.string.email), p.email)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { open(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + p.phone.replace(" ", "")))) }, modifier = Modifier.weight(1f).testTag("call_button")) {
                Icon(Icons.Outlined.Call, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.call))
            }
            OutlinedButton(onClick = { open(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:" + p.email))) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.Email, null); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.email))
            }
        }
    }
}

@Composable
private fun Detail(label: String, value: String) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}
