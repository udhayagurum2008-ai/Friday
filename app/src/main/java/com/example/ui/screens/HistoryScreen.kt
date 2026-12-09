package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ContactNicknameEntity
import com.example.data.local.MessageRole
import com.example.data.local.PersonalMemory
import com.example.data.local.ReminderEntity
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.DeepCyanContainer
import com.example.ui.theme.DeepGlassSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.MidnightDeck
import com.example.ui.theme.NeuralIndigo
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SilverMist
import com.example.ui.theme.StarlightWhite
import com.example.ui.theme.SubtleOutline
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    messages: List<ChatMessageEntity>,
    memories: List<PersonalMemory>,
    reminders: List<ReminderEntity>,
    nicknames: List<ContactNicknameEntity>,
    onDeleteMessage: (Long) -> Unit,
    onClearHistory: () -> Unit,
    onAddMemory: (fact: String, category: String) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onClearMemories: () -> Unit,
    onToggleReminder: (id: Long, completed: Boolean) -> Unit,
    onDeleteReminder: (Long) -> Unit,
    onSaveNickname: (nickname: String, contactName: String, phoneNumber: String) -> Unit,
    onDeleteNickname: (Long) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var showAddNicknameDialog by remember { mutableStateOf(false) }
    var showAddMemoryDialog by remember { mutableStateOf(false) }
    var showClearMemoriesConfirm by remember { mutableStateOf(false) }

    val timeFormat = remember { SimpleDateFormat("MMM d, h:mm a", Locale.US) }

    val screenTitle = when (selectedTab) {
        0 -> "History"
        1 -> "Personal Memory"
        2 -> "Reminders"
        else -> "Contact Nicknames"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(ObsidianVoid, MidnightDeck, ObsidianVoid))),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp)
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = screenTitle,
                    style = MaterialTheme.typography.headlineMedium,
                    color = StarlightWhite
                )
                if (selectedTab == 0 && messages.isNotEmpty()) {
                    TextButton(
                        onClick = onClearHistory,
                        modifier = Modifier.testTag("clear_history_button")
                    ) {
                        Text("Clear All", color = CoralAlert)
                    }
                } else if (selectedTab == 1 && memories.isNotEmpty()) {
                    TextButton(
                        onClick = { showClearMemoriesConfirm = true },
                        modifier = Modifier.testTag("clear_memories_button")
                    ) {
                        Text("Wipe Vault", color = CoralAlert)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        label = { Text("Commands (${messages.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DeepCyanContainer,
                            selectedLabelColor = ElectricCyan
                        ),
                        modifier = Modifier.testTag("tab_history_commands")
                    )
                }
                item {
                    FilterChip(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        label = { Text("Memory (${memories.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DeepCyanContainer,
                            selectedLabelColor = ElectricCyan
                        ),
                        modifier = Modifier.testTag("tab_history_memory")
                    )
                }
                item {
                    FilterChip(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        label = { Text("Reminders (${reminders.count { !it.isCompleted }})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DeepCyanContainer,
                            selectedLabelColor = ElectricCyan
                        ),
                        modifier = Modifier.testTag("tab_history_reminders")
                    )
                }
                item {
                    FilterChip(
                        selected = selectedTab == 3,
                        onClick = { selectedTab = 3 },
                        label = { Text("Nicknames (${nicknames.size})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = DeepCyanContainer,
                            selectedLabelColor = ElectricCyan
                        ),
                        modifier = Modifier.testTag("tab_history_nicknames")
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            when (selectedTab) {
                0 -> {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search command history…", color = SilverMist) },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = ElectricCyan) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = SubtleOutline,
                            focusedContainerColor = DeepGlassSurface,
                            unfocusedContainerColor = DeepGlassSurface
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))

                    val filtered = remember(messages, searchQuery) {
                        val reversed = messages.reversed()
                        if (searchQuery.isBlank()) reversed
                        else reversed.filter {
                            it.text.contains(searchQuery, ignoreCase = true) ||
                                it.commandId.orEmpty().contains(searchQuery, ignoreCase = true) ||
                                it.source.contains(searchQuery, ignoreCase = true)
                        }
                    }

                    if (filtered.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = if (messages.isEmpty()) "No commands yet — talk to Friday to build your history." else "No matching commands.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SilverMist
                            )
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            items(filtered, key = { it.id }) { msg ->
                                val isUser = msg.role == MessageRole.USER.name
                                val isGemini = msg.source == "GEMINI"
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
                                    border = BorderStroke(
                                        1.dp,
                                        when {
                                            isUser -> ElectricCyan.copy(alpha = 0.35f)
                                            isGemini -> NeuralIndigo.copy(alpha = 0.45f)
                                            else -> SubtleOutline
                                        }
                                    ),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Text(
                                                    text = if (isUser) "YOU" else "FRIDAY · ${msg.source}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = when {
                                                        isUser -> ElectricCyan
                                                        isGemini -> NeuralIndigo
                                                        else -> SilverMist
                                                    }
                                                )
                                                Text(
                                                    text = timeFormat.format(Date(msg.timestampMs)),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = SilverMist
                                                )
                                            }
                                            Text(msg.text, style = MaterialTheme.typography.bodyMedium, color = StarlightWhite)
                                            if (!msg.parsedSummary.isNullOrBlank()) {
                                                Text(
                                                    text = msg.parsedSummary,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = ElectricCyan.copy(alpha = 0.75f)
                                                )
                                            }
                                        }
                                        IconButton(onClick = { onDeleteMessage(msg.id) }) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = stringResource(R.string.cd_delete),
                                                tint = SilverMist
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = EmeraldOk, modifier = Modifier.size(16.dp))
                        Text(
                            text = "AES-256 encrypted on-device with Android Keystore. Say \"Remember my bike is parked in B2\" anytime.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SilverMist
                        )
                    }
                    Spacer(Modifier.height(12.dp))

                    if (memories.isEmpty()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "Nothing saved in memory yet. Tap + or say \"Remember that...\".",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SilverMist
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 84.dp)
                        ) {
                            items(memories, key = { it.id }) { mem ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
                                    border = BorderStroke(1.dp, NeuralIndigo.copy(alpha = 0.45f)),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(Icons.Rounded.Psychology, contentDescription = null, tint = NeuralIndigo)
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(mem.fact, style = MaterialTheme.typography.bodyMedium, color = StarlightWhite)
                                            Text(
                                                text = "${mem.category} · ${timeFormat.format(Date(mem.createdAtMs))}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SilverMist
                                            )
                                        }
                                        IconButton(onClick = { onDeleteMemory(mem.id) }) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = stringResource(R.string.cd_delete),
                                                tint = CoralAlert
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    Text(
                        text = "Say \"Remind me to call the dentist at 5 PM\" or \"Remind me in 20 minutes to take a break\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = SilverMist
                    )
                    Spacer(Modifier.height(12.dp))

                    if (reminders.isEmpty()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "No reminders scheduled yet.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SilverMist
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            items(reminders, key = { it.id }) { rem ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
                                    border = BorderStroke(
                                        1.dp,
                                        if (rem.isCompleted) SubtleOutline else ElectricCyan.copy(alpha = 0.4f)
                                    ),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Checkbox(
                                            checked = rem.isCompleted,
                                            onCheckedChange = { checked -> onToggleReminder(rem.id, checked) },
                                            colors = CheckboxDefaults.colors(
                                                checkedColor = EmeraldOk,
                                                uncheckedColor = ElectricCyan,
                                                checkmarkColor = ObsidianVoid
                                            )
                                        )
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text(
                                                text = rem.text,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (rem.isCompleted) SilverMist else StarlightWhite,
                                                textDecoration = if (rem.isCompleted) TextDecoration.LineThrough else TextDecoration.None
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(Icons.Rounded.Alarm, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(14.dp))
                                                Text(
                                                    text = timeFormat.format(Date(rem.triggerAtMs)),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = SilverMist
                                                )
                                            }
                                        }
                                        IconButton(onClick = { onDeleteReminder(rem.id) }) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = stringResource(R.string.cd_delete),
                                                tint = CoralAlert
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    Text(
                        text = "Map nicknames like \"Amma\", \"Appa\", or \"Bestie\" to a real contact name or phone number so \"Call Amma\" or \"WhatsApp Amma\" works instantly.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SilverMist
                    )
                    Spacer(Modifier.height(12.dp))

                    if (nicknames.isEmpty()) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "No contact nicknames saved yet. Tap + to add one.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SilverMist
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = 84.dp)
                        ) {
                            items(nicknames, key = { it.id }) { nick ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
                                    border = BorderStroke(1.dp, SubtleOutline),
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(Icons.Rounded.Person, contentDescription = null, tint = ElectricCyan)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "\"${nick.nickname.replaceFirstChar { it.uppercase() }}\" -> ${nick.contactName}",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = StarlightWhite
                                            )
                                            if (nick.phoneNumber.isNotBlank()) {
                                                Text(nick.phoneNumber, style = MaterialTheme.typography.labelSmall, color = SilverMist)
                                            }
                                        }
                                        IconButton(onClick = { onDeleteNickname(nick.id) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.cd_delete), tint = CoralAlert)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (selectedTab == 1) {
            FloatingActionButton(
                onClick = { showAddMemoryDialog = true },
                containerColor = NeuralIndigo,
                contentColor = StarlightWhite,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
                    .testTag("add_memory_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add personal memory")
            }
        } else if (selectedTab == 3) {
            FloatingActionButton(
                onClick = { showAddNicknameDialog = true },
                containerColor = ElectricCyan,
                contentColor = ObsidianVoid,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(20.dp)
                    .testTag("add_nickname_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.cd_add_nickname))
            }
        }
    }

    if (showAddNicknameDialog) {
        AddNicknameDialog(
            onDismiss = { showAddNicknameDialog = false },
            onSave = { nick, name, num ->
                onSaveNickname(nick, name, num)
                showAddNicknameDialog = false
            }
        )
    }

    if (showAddMemoryDialog) {
        AddMemoryDialog(
            onDismiss = { showAddMemoryDialog = false },
            onSave = { fact, category ->
                onAddMemory(fact, category)
                showAddMemoryDialog = false
            }
        )
    }

    if (showClearMemoriesConfirm) {
        AlertDialog(
            onDismissRequest = { showClearMemoriesConfirm = false },
            containerColor = MidnightDeck,
            title = { Text("Wipe Encrypted Memory Vault?", color = StarlightWhite) },
            text = { Text("This permanently deletes all ${memories.size} saved personal memories from your device.", color = SilverMist) },
            confirmButton = {
                Button(
                    onClick = {
                        onClearMemories()
                        showClearMemoriesConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CoralAlert, contentColor = ObsidianVoid)
                ) {
                    Text("Wipe All")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearMemoriesConfirm = false }) {
                    Text("Cancel", color = SilverMist)
                }
            }
        )
    }
}

@Composable
private fun AddMemoryDialog(
    onDismiss: () -> Unit,
    onSave: (fact: String, category: String) -> Unit
) {
    var fact by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Personal") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightDeck,
        title = { Text("Remember a Fact", color = StarlightWhite) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = fact,
                    onValueChange = { fact = it },
                    label = { Text("Fact (e.g., Bike parked in B2)") },
                    maxLines = 3
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("Category (Personal, Work, Health)") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(fact, category.ifBlank { "Personal" }) },
                enabled = fact.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianVoid)
            ) {
                Text("Save Encrypted")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SilverMist)
            }
        }
    )
}

@Composable
private fun AddNicknameDialog(
    onDismiss: () -> Unit,
    onSave: (nickname: String, contactName: String, phoneNumber: String) -> Unit
) {
    var nickname by remember { mutableStateOf("") }
    var contactName by remember { mutableStateOf("") }
    var phoneNumber by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MidnightDeck,
        title = { Text("Add Contact Nickname", color = StarlightWhite) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nickname,
                    onValueChange = { nickname = it },
                    label = { Text("Nickname (e.g., Amma)") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = contactName,
                    onValueChange = { contactName = it },
                    label = { Text("Saved Contact Name") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = phoneNumber,
                    onValueChange = { phoneNumber = it },
                    label = { Text("Phone Number (optional)") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(nickname, contactName, phoneNumber) },
                enabled = nickname.isNotBlank() && contactName.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianVoid)
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SilverMist)
            }
        }
    )
}
