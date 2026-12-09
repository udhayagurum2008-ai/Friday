package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.diagnostics.FixActionType
import com.example.core.diagnostics.OemBatteryGuide
import com.example.core.diagnostics.SelfCheckItem
import com.example.ui.theme.AmberContainer
import com.example.ui.theme.AmberWarn
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CoralContainer
import com.example.ui.theme.DeepGlassSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.MidnightDeck
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SilverMist
import com.example.ui.theme.StarlightWhite
import com.example.ui.theme.SubtleOutline

@Composable
fun SelfCheckScreen(
    items: List<SelfCheckItem>,
    batteryGuides: List<OemBatteryGuide>,
    voskImportMessage: String?,
    onRefresh: () -> Unit,
    onStartService: () -> Unit,
    onImportVoskZip: (Uri) -> Unit,
    onDismissVoskMessage: () -> Unit
) {
    val context = LocalContext.current

    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        onRefresh()
    }

    val zipPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) onImportVoskZip(uri)
    }

    val openAppSettings: () -> Unit = {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    val openBatteryOptSettings: () -> Unit = {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val started = runCatching { context.startActivity(direct) }.isSuccess
        if (!started) {
            val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching { context.startActivity(fallback) }
        }
    }

    val healthyCount = items.count { it.isHealthy }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(ObsidianVoid, MidnightDeck, ObsidianVoid))),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 620.dp),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Self-Check Diagnostics",
                            style = MaterialTheme.typography.headlineMedium,
                            color = StarlightWhite
                        )
                        Text(
                            text = "$healthyCount of ${items.size} systems green",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (healthyCount == items.size) EmeraldOk else ElectricCyan
                        )
                    }
                    IconButton(
                        onClick = onRefresh,
                        modifier = Modifier.testTag("self_check_refresh_button")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh diagnostics", tint = ElectricCyan)
                    }
                }
            }

            if (!voskImportMessage.isNullOrBlank()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
                        border = BorderStroke(1.dp, ElectricCyan),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = voskImportMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = StarlightWhite,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = onDismissVoskMessage,
                                colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianVoid),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("OK")
                            }
                        }
                    }
                }
            }

            items(items, key = { it.id }) { check ->
                SelfCheckCard(
                    item = check,
                    onFix = {
                        when (check.fixAction) {
                            FixActionType.REQUEST_PERMISSION -> {
                                check.permissionName?.let { permLauncher.launch(it) } ?: openAppSettings()
                            }
                            FixActionType.START_LISTENER_SERVICE -> onStartService()
                            FixActionType.OPEN_BATTERY_SETTINGS -> openBatteryOptSettings()
                            FixActionType.OPEN_NOTIFICATION_LISTENER_SETTINGS -> {
                                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { context.startActivity(intent) }
                            }
                            FixActionType.OPEN_ACCESSIBILITY_SETTINGS -> {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                            FixActionType.OPEN_OVERLAY_SETTINGS -> {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${context.packageName}")
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                            FixActionType.OPEN_WRITE_SETTINGS -> {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_MANAGE_WRITE_SETTINGS,
                                            Uri.parse("package:${context.packageName}")
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                            FixActionType.OPEN_DND_SETTINGS -> {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                            FixActionType.OPEN_ASSISTANT_SETTINGS -> {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_VOICE_INPUT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                            FixActionType.IMPORT_VOSK_MODEL -> zipPicker.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                            FixActionType.OPEN_APP_SETTINGS -> openAppSettings()
                            FixActionType.NONE -> Unit
                        }
                    }
                )
            }

            item {
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.BatteryAlert, contentDescription = null, tint = AmberWarn)
                    Text(
                        text = "Phone Brand Battery Optimization Guide",
                        style = MaterialTheme.typography.titleMedium,
                        color = StarlightWhite
                    )
                }
                Text(
                    text = "Prevent your phone manufacturer from pausing Friday when the screen turns off.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SilverMist,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            items(batteryGuides, key = { it.brand }) { guide ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
                    border = BorderStroke(
                        1.dp,
                        if (guide.isCurrentDevice) ElectricCyan else SubtleOutline
                    ),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(guide.brand, style = MaterialTheme.typography.titleMedium, color = StarlightWhite)
                            if (guide.isCurrentDevice) {
                                Surface(color = EmeraldContainer, shape = CircleShape) {
                                    Text(
                                        text = "YOUR DEVICE",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = EmeraldOk,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(guide.steps, style = MaterialTheme.typography.bodySmall, color = SilverMist)
                    }
                }
            }
        }
    }
}

@Composable
private fun SelfCheckCard(
    item: SelfCheckItem,
    onFix: () -> Unit
) {
    val badgeBg = when {
        item.isHealthy && !item.isOptional -> EmeraldContainer
        item.isHealthy && item.isOptional -> AmberContainer
        else -> CoralContainer
    }
    val statusColor = when {
        item.isHealthy && !item.isOptional -> EmeraldOk
        item.isHealthy && item.isOptional -> AmberWarn
        else -> CoralAlert
    }
    val statusIcon = when {
        item.isHealthy && !item.isOptional -> Icons.Rounded.CheckCircle
        item.isHealthy && item.isOptional -> Icons.Rounded.Warning
        else -> Icons.Rounded.Error
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.42f)),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(statusIcon, contentDescription = null, tint = statusColor, modifier = Modifier.size(22.dp))
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(item.title, style = MaterialTheme.typography.titleMedium, color = StarlightWhite)
                Text(item.detail, style = MaterialTheme.typography.bodySmall, color = SilverMist)
            }

            if (item.fixAction != FixActionType.NONE) {
                Button(
                    onClick = onFix,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (item.isHealthy) SubtleOutline else ElectricCyan,
                        contentColor = if (item.isHealthy) StarlightWhite else ObsidianVoid
                    ),
                    modifier = Modifier.testTag("self_check_fix_${item.id}")
                ) {
                    Text(
                        text = item.fixLabel.ifBlank { stringResource(R.string.btn_fix) },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
