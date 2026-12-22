// Inaya — Copyright 2026 Soriful Islam Mogdo (Mogdo Studio)
// Licensed under the Apache License, Version 2.0.
package com.soriful.inaya.ui

import android.app.Application
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.soriful.inaya.InayaApp
import com.soriful.inaya.data.MemoryRepository
import com.soriful.inaya.data.db.MemoryEntity
import com.soriful.inaya.data.db.MessageEntity
import com.soriful.inaya.ui.theme.InayaBg
import com.soriful.inaya.ui.theme.InayaError
import com.soriful.inaya.ui.theme.InayaOnSurface
import com.soriful.inaya.ui.theme.InayaOnSurfaceDim
import com.soriful.inaya.ui.theme.InayaPeach
import com.soriful.inaya.ui.theme.InayaSage
import com.soriful.inaya.ui.theme.InayaSurface
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MemoryViewModel(app: Application) : AndroidViewModel(app) {
    private val container = (app as InayaApp).container
    private val repo = container.memoryRepository
    private val chat = container.chatRepository

    val query = MutableStateFlow("")

    val messages: StateFlow<List<MessageEntity>> = chat.messages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val memories: StateFlow<List<MemoryEntity>> =
        combine(repo.memories, query) { all, q -> all to q.trim() }
            .mapLatest { (all, q) ->
                if (q.isEmpty()) all
                else {
                    delay(180)
                    runCatching { repo.search(q, 120) }.getOrDefault(emptyList())
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setQuery(value: String) {
        query.value = value
    }

    fun add(content: String, category: String) {
        viewModelScope.launch { repo.add(content, category, "user") }
    }

    fun update(id: Long, content: String, category: String) {
        viewModelScope.launch { repo.update(id, content, category) }
    }

    fun delete(id: Long) {
        viewModelScope.launch { repo.delete(id) }
    }

    fun setPinned(id: Long, pinned: Boolean) {
        viewModelScope.launch { repo.setPinned(id, pinned) }
    }

    fun clearHistory() {
        viewModelScope.launch { chat.clearHistory() }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MemoryManagerRoute(onBack: () -> Unit, vm: MemoryViewModel = viewModel()) {
    val memories by vm.memories.collectAsState()
    val messages by vm.messages.collectAsState()
    val query by vm.query.collectAsState()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<MemoryEntity?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = InayaBg,
        topBar = {
            TopAppBar(
                title = { Text("Memory Manager") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = InayaBg,
                    titleContentColor = InayaOnSurface,
                    navigationIconContentColor = InayaOnSurface
                )
            )
        },
        floatingActionButton = {
            if (tab == 0) {
                ExtendedFloatingActionButton(
                    onClick = { adding = true },
                    containerColor = InayaPeach,
                    contentColor = Color(0xFF2B1606),
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("Add memory") }
                )
            }
        }
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    label = { Text("Memories (${memories.size})") }
                )
                FilterChip(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    label = { Text("Chat history (${messages.size})") }
                )
            }

            if (tab == 0) {
                OutlinedTextField(
                    value = query,
                    onValueChange = vm::setQuery,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    placeholder = { Text("Search memories…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { vm.setQuery("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp)
                )
                if (memories.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (query.isBlank()) {
                                "No memories yet.\nInaya saves facts you share automatically.\nTap “Add memory” to write one yourself."
                            } else {
                                "No memories match “$query”."
                            },
                            color = InayaOnSurfaceDim,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(memories, key = { it.id }) { memory ->
                            MemoryCard(
                                memory = memory,
                                onTogglePin = { vm.setPinned(memory.id, !memory.pinned) },
                                onEdit = { editing = memory },
                                onDelete = { vm.delete(memory.id) }
                            )
                        }
                    }
                }
            } else {
                if (messages.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize().padding(28.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No chat history yet.",
                            color = InayaOnSurfaceDim,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 40.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item(key = "clear") {
                            OutlinedButton(
                                onClick = { confirmClear = true },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = InayaError),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Clear chat history")
                            }
                        }
                        items(messages.asReversed(), key = { it.id }) { msg ->
                            HistoryRow(msg)
                        }
                    }
                }
            }
        }
    }

    if (adding || editing != null) {
        val target = editing
        MemoryEditDialog(
            initial = target,
            onDismiss = {
                adding = false
                editing = null
            },
            onSave = { content, category ->
                if (target != null) vm.update(target.id, content, category) else vm.add(content, category)
                adding = false
                editing = null
            }
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear chat history?") },
            text = { Text("This deletes all saved chat messages on this device. Your saved memories stay.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearHistory()
                    confirmClear = false
                }) { Text("Clear", color = InayaError) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun MemoryCard(memory: MemoryEntity, onTogglePin: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = InayaSurface,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f))
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(color = categoryColor(memory.category), shape = RoundedCornerShape(50)) {
                    Text(
                        text = memory.category,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF1E1410)
                    )
                }
                if (memory.pinned) {
                    Spacer(Modifier.width(6.dp))
                    Surface(color = InayaPeach.copy(alpha = 0.2f), shape = RoundedCornerShape(50)) {
                        Text(
                            text = "pinned",
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = InayaPeach
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    text = formatDate(memory.updatedAt),
                    fontSize = 10.sp,
                    color = InayaOnSurfaceDim
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = memory.content,
                style = MaterialTheme.typography.bodyMedium,
                color = InayaOnSurface
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onTogglePin) {
                    Icon(
                        Icons.Rounded.PushPin,
                        contentDescription = null,
                        tint = if (memory.pinned) InayaPeach else InayaOnSurfaceDim,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(if (memory.pinned) "Unpin" else "Pin", fontSize = 12.sp, color = if (memory.pinned) InayaPeach else InayaOnSurfaceDim)
                }
                TextButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Edit", fontSize = 12.sp)
                }
                TextButton(onClick = onDelete) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, tint = InayaError, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Delete", fontSize = 12.sp, color = InayaError)
                }
            }
        }
    }
}

@Composable
private fun HistoryRow(msg: MessageEntity) {
    val isUser = msg.role == "user"
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (isUser) Color(0xFF33251C) else InayaSurface,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.06f))
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (isUser) "You" else "Inaya",
                    color = if (isUser) InayaPeach else InayaSage,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.weight(1f))
                Text(formatDate(msg.createdAt), color = InayaOnSurfaceDim, fontSize = 10.sp)
            }
            Spacer(Modifier.height(3.dp))
            Text(msg.content, style = MaterialTheme.typography.bodySmall, color = InayaOnSurface)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MemoryEditDialog(
    initial: MemoryEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var content by remember(initial) { mutableStateOf(initial?.content ?: "") }
    var category by remember(initial) { mutableStateOf(initial?.category ?: "note") }
    val categories = MemoryRepository.CATEGORIES.split(",")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add memory" else "Edit memory") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("e.g. User's name is Rahim. User loves tea.") },
                    minLines = 2,
                    maxLines = 6,
                    shape = RoundedCornerShape(14.dp)
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    categories.forEach { c ->
                        FilterChip(
                            selected = category == c,
                            onClick = { category = c },
                            label = { Text(c, fontSize = 11.sp) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(content, category) },
                enabled = content.trim().length >= 2
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun categoryColor(category: String): Color = when (category) {
    "identity" -> InayaPeach
    "language" -> Color(0xFF8CC7E8)
    "pref" -> InayaSage
    "routine" -> Color(0xFFA9D6A0)
    "date" -> Color(0xFF9CC9E8)
    "explicit" -> Color(0xFFE9A8A0)
    "summary" -> Color(0xFFC6B3E8)
    "fact" -> Color(0xFFE8D2A6)
    else -> Color(0xFFCDBCB2)
}

private fun formatDate(timestamp: Long): String {
    if (timestamp <= 0L) return ""
    return SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(timestamp))
}
