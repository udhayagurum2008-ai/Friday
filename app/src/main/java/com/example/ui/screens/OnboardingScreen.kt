package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contacts
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.DeepGlassSurface
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldOk
import com.example.ui.theme.MidnightDeck
import com.example.ui.theme.NeuralIndigo
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SilverMist
import com.example.ui.theme.StarlightWhite
import com.example.ui.theme.SubtleOutline

@Composable
fun OnboardingScreen(
    initialName: String,
    hasPermission: (String) -> Boolean,
    onComplete: (userName: String) -> Unit
) {
    val context = LocalContext.current
    var step by remember { mutableIntStateOf(0) }
    var userName by remember { mutableStateOf(if (initialName == "Boss") "" else initialName) }
    var permissionRefreshTick by remember { mutableIntStateOf(0) }
    var deniedPermissionHint by remember { mutableStateOf(false) }

    val totalSteps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) 5 else 4

    val singlePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissionRefreshTick++
        deniedPermissionHint = !granted
    }

    val openAppSettings: () -> Unit = {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    // Re-read permission status whenever launcher completes
    val micGranted = remember(permissionRefreshTick) { hasPermission(Manifest.permission.RECORD_AUDIO) }
    val notifGranted = remember(permissionRefreshTick) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        } else true
    }
    val contactsGranted = remember(permissionRefreshTick) { hasPermission(Manifest.permission.READ_CONTACTS) }
    val callGranted = remember(permissionRefreshTick) { hasPermission(Manifest.permission.CALL_PHONE) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(ObsidianVoid, MidnightDeck, ObsidianVoid)
                )
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top step indicator
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.friday_wordmark),
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricCyan
                    )
                    Text(
                        text = "STEP ${step + 1} / $totalSteps",
                        style = MaterialTheme.typography.labelSmall,
                        color = SilverMist
                    )
                }
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = { (step + 1).toFloat() / totalSteps.toFloat() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                    color = ElectricCyan,
                    trackColor = SubtleOutline
                )
            }

            // Step Content
            AnimatedContent(
                targetState = step,
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 20.dp),
                label = "onboardingStep"
            ) { currentStep ->
                when (currentStep) {
                    0 -> WelcomeNameStep(
                        userName = userName,
                        onNameChange = { userName = it }
                    )

                    1 -> PermissionWizardStep(
                        icon = Icons.Rounded.Mic,
                        title = "Hands-Free Microphone",
                        whyText = "Friday listens locally on your device for \"Ok Friday\" or \"Hey Friday\" and captures your voice commands. Audio is never recorded or stored.",
                        isGranted = micGranted,
                        showSettingsHint = deniedPermissionHint && !micGranted,
                        onRequest = {
                            deniedPermissionHint = false
                            singlePermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        onOpenSettings = openAppSettings
                    )

                    2 -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        PermissionWizardStep(
                            icon = Icons.Rounded.NotificationsActive,
                            title = "Always-On Indicator",
                            whyText = "Android requires a subtle status notification so Friday's background listener can stay awake when your screen is off, with one-tap Pause and Speak buttons.",
                            isGranted = notifGranted,
                            showSettingsHint = deniedPermissionHint && !notifGranted,
                            onRequest = {
                                deniedPermissionHint = false
                                singlePermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            },
                            onOpenSettings = openAppSettings
                        )
                    } else {
                        ContactsAndCallStep(
                            contactsGranted = contactsGranted,
                            callGranted = callGranted,
                            onGrantContacts = { singlePermLauncher.launch(Manifest.permission.READ_CONTACTS) },
                            onGrantCall = { singlePermLauncher.launch(Manifest.permission.CALL_PHONE) },
                            onOpenSettings = openAppSettings
                        )
                    }

                    3 -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        ContactsAndCallStep(
                            contactsGranted = contactsGranted,
                            callGranted = callGranted,
                            onGrantContacts = { singlePermLauncher.launch(Manifest.permission.READ_CONTACTS) },
                            onGrantCall = { singlePermLauncher.launch(Manifest.permission.CALL_PHONE) },
                            onOpenSettings = openAppSettings
                        )
                    } else {
                        ReadyStep(userName = userName.ifBlank { "Boss" })
                    }

                    else -> ReadyStep(userName = userName.ifBlank { "Boss" })
                }
            }

            // Bottom Navigation Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (step > 0 && step < totalSteps - 1) {
                    TextButton(
                        onClick = {
                            deniedPermissionHint = false
                            step++
                        },
                        modifier = Modifier.testTag("onboarding_skip_button")
                    ) {
                        Text(stringResource(R.string.onboarding_skip), color = SilverMist)
                    }
                } else {
                    Spacer(Modifier.size(1.dp))
                }

                val isLastStep = step == totalSteps - 1
                Button(
                    onClick = {
                        deniedPermissionHint = false
                        if (isLastStep) {
                            onComplete(userName.ifBlank { "Boss" })
                        } else {
                            step++
                        }
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricCyan,
                        contentColor = ObsidianVoid
                    ),
                    modifier = Modifier
                        .height(52.dp)
                        .testTag(if (isLastStep) "onboarding_finish_button" else "onboarding_next_button")
                ) {
                    Text(
                        text = stringResource(
                            if (isLastStep) R.string.onboarding_finish else R.string.onboarding_continue
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun WelcomeNameStep(
    userName: String,
    onNameChange: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .clip(RoundedCornerShape(24.dp))
        ) {
            Image(
                painter = painterResource(R.drawable.img_friday_onboarding_hero_1796784471709),
                contentDescription = "Friday holographic sphere artwork",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, ObsidianVoid.copy(alpha = 0.85f))
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp)
            ) {
                Text(
                    text = stringResource(R.string.onboarding_welcome_title),
                    style = MaterialTheme.typography.displayMedium,
                    color = StarlightWhite
                )
            }
        }

        Text(
            text = stringResource(R.string.onboarding_welcome_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = SilverMist
        )

        OutlinedTextField(
            value = userName,
            onValueChange = onNameChange,
            label = { Text(stringResource(R.string.onboarding_name_label)) },
            placeholder = { Text(stringResource(R.string.onboarding_name_placeholder)) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ElectricCyan,
                unfocusedBorderColor = SubtleOutline,
                focusedContainerColor = DeepGlassSurface,
                unfocusedContainerColor = DeepGlassSurface
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("onboarding_name_input")
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
            border = BorderStroke(1.dp, SubtleOutline),
            shape = RoundedCornerShape(18.dp)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = EmeraldOk)
                Text(
                    text = "Privacy-first: Wake word and offline commands run directly on your phone. Nothing is recorded or uploaded.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SilverMist
                )
            }
        }
    }
}

@Composable
private fun PermissionWizardStep(
    icon: ImageVector,
    title: String,
    whyText: String,
    isGranted: Boolean,
    showSettingsHint: Boolean,
    onRequest: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(20.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(if (isGranted) EmeraldContainer else DeepGlassSurface),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isGranted) Icons.Rounded.CheckCircle else icon,
                contentDescription = null,
                tint = if (isGranted) EmeraldOk else ElectricCyan,
                modifier = Modifier.size(36.dp)
            )
        }

        Text(
            text = title,
            style = MaterialTheme.typography.displayMedium,
            color = StarlightWhite
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
            border = BorderStroke(1.dp, SubtleOutline),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "WHY FRIDAY NEEDS THIS",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan
                )
                Text(
                    text = whyText,
                    style = MaterialTheme.typography.bodyLarge,
                    color = SilverMist
                )
            }
        }

        if (isGranted) {
            Card(
                colors = CardDefaults.cardColors(containerColor = EmeraldContainer),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = EmeraldOk)
                    Text("Permission granted — ready to go!", color = EmeraldOk, style = MaterialTheme.typography.labelLarge)
                }
            }
        } else {
            Button(
                onClick = onRequest,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = NeuralIndigo, contentColor = StarlightWhite),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("onboarding_grant_button")
            ) {
                Text(stringResource(R.string.onboarding_grant), style = MaterialTheme.typography.labelLarge)
            }

            if (showSettingsHint) {
                OutlinedButton(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, ElectricCyan),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                ) {
                    Text(stringResource(R.string.btn_open_settings), color = ElectricCyan)
                }
            }
        }
    }
}

@Composable
private fun ContactsAndCallStep(
    contactsGranted: Boolean,
    callGranted: Boolean,
    onGrantContacts: () -> Unit,
    onGrantCall: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = "Contacts & Hands-Free Calls",
            style = MaterialTheme.typography.displayMedium,
            color = StarlightWhite
        )
        Text(
            text = "Optional permissions so you can say \"Call Amma\" or \"Call Rahul\". Friday always asks for your \"Yes\" before placing a call.",
            style = MaterialTheme.typography.bodyLarge,
            color = SilverMist
        )

        PermissionInlineRow(
            icon = Icons.Rounded.Contacts,
            title = "Read Contacts",
            subtitle = "Find phone numbers by name or nickname",
            granted = contactsGranted,
            onGrant = onGrantContacts
        )

        PermissionInlineRow(
            icon = Icons.Rounded.Phone,
            title = "Place Phone Calls",
            subtitle = "Dial directly hands-free after your confirmation",
            granted = callGranted,
            onGrant = onGrantCall
        )

        if (!contactsGranted || !callGranted) {
            TextButton(onClick = onOpenSettings) {
                Text("Need to enable manually? Open App Settings", color = ElectricCyan)
            }
        }
    }
}

@Composable
private fun PermissionInlineRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    onGrant: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
        border = BorderStroke(1.dp, if (granted) EmeraldOk.copy(alpha = 0.5f) else SubtleOutline),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else icon,
                contentDescription = null,
                tint = if (granted) EmeraldOk else ElectricCyan
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = StarlightWhite)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = SilverMist)
            }
            if (!granted) {
                Button(
                    onClick = onGrant,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricCyan, contentColor = ObsidianVoid)
                ) {
                    Text("Allow")
                }
            }
        }
    }
}

@Composable
private fun ReadyStep(userName: String) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(EmeraldContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = EmeraldOk,
                modifier = Modifier.size(36.dp)
            )
        }
        Text(
            text = "You're all set, $userName.",
            style = MaterialTheme.typography.displayMedium,
            color = StarlightWhite
        )
        Text(
            text = "Say \"Ok Friday\" or tap the glowing orb anytime. Try these commands right away:",
            style = MaterialTheme.typography.bodyLarge,
            color = SilverMist
        )
        val starters = listOf(
            "\"Turn on flashlight\"",
            "\"Set volume to 60%\"",
            "\"Play Arijit Singh on Spotify\"",
            "\"Set a timer for 5 minutes\"",
            "\"Open Instagram\" (or try \"Open Instagrm\"!)",
            "\"Check battery level\""
        )
        Card(
            colors = CardDefaults.cardColors(containerColor = DeepGlassSurface),
            border = BorderStroke(1.dp, SubtleOutline),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                starters.forEach { phrase ->
                    Text(
                        text = phrase,
                        style = MaterialTheme.typography.labelMedium,
                        color = ElectricCyan
                    )
                }
            }
        }
    }
}
