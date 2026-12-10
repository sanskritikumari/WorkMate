package com.workmate.app.ui.news

import com.workmate.app.ui.components.relativeTime
import androidx.compose.ui.res.stringResource
import com.workmate.app.R
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.workmate.app.core.model.Announcement
import com.workmate.app.data.AnnouncementRepository
import com.workmate.app.ui.components.EmptyState
import com.workmate.app.ui.components.Format
import com.workmate.app.ui.components.SectionCard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class NewsViewModel @Inject constructor(private val repo: AnnouncementRepository) : ViewModel() {
    val items = repo.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    suspend fun get(id: String) = repo.get(id)
    fun markRead(id: String) = viewModelScope.launch { repo.markRead(id) }
    init { viewModelScope.launch { repo.refresh() } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewsListScreen(onBack: () -> Unit, onOpen: (String) -> Unit, vm: NewsViewModel = hiltViewModel()) {
    val items by vm.items.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.news_title)) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } }
        )
        LazyColumn(Modifier.fillMaxSize().testTag("news_list"), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val list = items
            if (list != null && list.isEmpty()) item { EmptyState(Icons.Outlined.Campaign, stringResource(R.string.news_empty_title), stringResource(R.string.news_empty_body)) }
            items(list.orEmpty(), key = { it.first.id }) { (a, read) ->
                SectionCard(null, modifier = Modifier.clickable { onOpen(a.id) }.testTag("news_${a.id}")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (a.pinned) Icon(Icons.Outlined.PushPin, stringResource(R.string.pinned), tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 6.dp))
                        Text(a.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = if (read) FontWeight.Normal else FontWeight.Bold))
                    }
                    Text(a.body, maxLines = 2, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${a.author} · ${relativeTime(a.publishedAt)}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewsDetailScreen(id: String, onBack: () -> Unit, vm: NewsViewModel = hiltViewModel()) {
    var item by remember { mutableStateOf<Announcement?>(null) }
    LaunchedEffect(id) { item = vm.get(id); vm.markRead(id) }
    Column(Modifier.fillMaxSize()) {
        TopAppBar(
            title = { Text(stringResource(R.string.announcement)) },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.back)) } }
        )
        item?.let { a ->
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp).testTag("news_detail"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(a.title, style = MaterialTheme.typography.headlineSmall)
                Text("${a.author} · ${relativeTime(a.publishedAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(a.body, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}
