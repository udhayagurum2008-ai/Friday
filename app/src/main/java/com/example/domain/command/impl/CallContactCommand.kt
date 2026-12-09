package com.example.domain.command.impl

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.example.data.local.FridayPreferencesRepository
import com.example.data.repository.FridayHistoryRepository
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.FuzzyMatcher
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CallContactCommand @Inject constructor(
    @ApplicationContext private val context: Context,
    private val historyRepository: FridayHistoryRepository,
    private val preferencesRepository: FridayPreferencesRepository
) : FridayCommand {

    override val id: String = "call_contact"
    override val displayName: String = "Phone Calls"
    override val category: CommandCategory = CommandCategory.CALLS
    override val priority: Int = 92

    override val keywords: List<String> = listOf(
        "call", "dial", "redial", "speaker on", "speaker off"
    )

    override val examplePhrases: List<String> = listOf(
        "Call Amma",
        "Call Rahul on mobile",
        "Dial 9876543210",
        "Speaker on"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "call_contact",
        description = "Call a contact by name, nickname, or phone number, or toggle speakerphone.",
        parameters = listOf(
            ToolParameterSpec("name", "string", "Contact name, nickname, or digits to call"),
            ToolParameterSpec("number_type", "string", "Optional number label: mobile, home, work", required = false)
        )
    )

    private var lastDialedLabel: String? = null
    private var lastDialedNumber: String? = null

    private val speakerOnRegex = Regex("^(?:turn\\s+on\\s+speaker|speaker\\s+on|speakerphone\\s+on|put\\s+on\\s+speaker)$")
    private val speakerOffRegex = Regex("^(?:turn\\s+off\\s+speaker|speaker\\s+off|speakerphone\\s+off)$")
    private val redialRegex = Regex("^(?:redial|call\\s+(?:back|last\\s+number|again))$")
    private val callRegex = Regex("^(?:call|dial|phone|ring)\\s+(.+?)(?:\\s+(?:on\\s+)?(mobile|home|work|office))?$")

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        if (speakerOnRegex.matches(normalizedInput)) {
            return CommandMatch(this, mapOf("action" to "speaker_on"), 0.96f, "Turn speakerphone on")
        }
        if (speakerOffRegex.matches(normalizedInput)) {
            return CommandMatch(this, mapOf("action" to "speaker_off"), 0.96f, "Turn speakerphone off")
        }
        if (redialRegex.matches(normalizedInput)) {
            return CommandMatch(this, mapOf("action" to "redial"), 0.94f, "Redial last number")
        }
        val match = callRegex.find(normalizedInput) ?: return null
        val target = match.groupValues[1].trim()
        val numberType = match.groupValues.getOrNull(2)?.trim().orEmpty()
        if (target.isBlank()) return null

        return CommandMatch(
            command = this,
            params = mapOf("action" to "call", "name" to target, "number_type" to numberType),
            confidence = 0.93f,
            summary = "Call '$target'" + if (numberType.isNotBlank()) " ($numberType)" else ""
        )
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        return when (params["action"]) {
            "speaker_on" -> setSpeakerphone(true, userName)
            "speaker_off" -> setSpeakerphone(false, userName)
            "redial" -> handleRedial(userName)
            else -> handleCall(params["name"].orEmpty(), params["number_type"].orEmpty(), userName)
        }
    }

    private fun setSpeakerphone(enabled: Boolean, userName: String): CommandResult {
        return try {
            val am = context.getSystemService(AudioManager::class.java)
                ?: return CommandResult.Error("Audio service unavailable.", id)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (enabled) {
                    val speaker = am.availableCommunicationDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                    }
                    if (speaker != null) am.setCommunicationDevice(speaker)
                } else {
                    am.clearCommunicationDevice()
                }
            } else {
                @Suppress("DEPRECATION")
                am.isSpeakerphoneOn = enabled
            }
            val state = if (enabled) "on" else "off"
            CommandResult.Success("Speakerphone is $state, $userName.", commandId = id)
        } catch (e: Exception) {
            CommandResult.Error("Couldn't change speakerphone: ${e.localizedMessage}", id)
        }
    }

    private suspend fun handleRedial(userName: String): CommandResult {
        val number = lastDialedNumber
            ?: return CommandResult.Error("You haven't placed a call through Friday yet, $userName.", id)
        val label = lastDialedLabel ?: number
        return prepareCallWithConfirmation(label, number, "last dialed", userName)
    }

    private suspend fun handleCall(rawTarget: String, numberType: String, userName: String): CommandResult {
        val target = rawTarget.trim()
        if (target.isBlank()) {
            return CommandResult.Error("Who would you like to call, $userName?", id)
        }

        // Direct phone number?
        val digitsOnly = target.filter { it.isDigit() || it == '+' }
        if (digitsOnly.length >= 6 && digitsOnly.count { it.isDigit() } >= target.count { it.isLetterOrDigit() } - 1) {
            return prepareCallWithConfirmation(digitsOnly, digitsOnly, "direct number", userName)
        }

        // Check custom user nicknames first (e.g., "Amma")
        val nicknames = historyRepository.getAllNicknames()
        val nicknameMatch = FuzzyMatcher.findBestMatch(target, nicknames) { it.nickname }
        val resolvedName = if (nicknameMatch != null && nicknameMatch.second >= 0.80f) {
            val nick = nicknameMatch.first
            if (nick.phoneNumber.isNotBlank()) {
                return prepareCallWithConfirmation(
                    displayName = "${nick.nickname.replaceFirstChar { it.uppercase() }} (${nick.contactName})",
                    phoneNumber = nick.phoneNumber,
                    numberLabel = "saved nickname",
                    userName = userName
                )
            }
            nick.contactName
        } else {
            target
        }

        // Need READ_CONTACTS to search the phonebook
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return CommandResult.PermissionRequired(
                permission = Manifest.permission.READ_CONTACTS,
                spokenResponse = "I need Contacts access to look up $resolvedName, $userName. Open Self-Check to grant it.",
                commandId = id
            )
        }

        val contacts = queryContacts()
        if (contacts.isEmpty()) {
            return CommandResult.Error("I couldn't find any contacts with phone numbers on your phone.", id)
        }

        val grouped = contacts.groupBy { it.name }
        val bestName = FuzzyMatcher.findBestMatch(resolvedName, grouped.keys.toList()) { it }
            ?: return CommandResult.Error("I couldn't find $resolvedName in your contacts, $userName.", id)

        val (contactName, score) = bestName
        if (score < 0.52f) {
            return CommandResult.Error("I couldn't find anyone named $resolvedName in your contacts, $userName.", id)
        }

        val numbers = grouped[contactName].orEmpty()
        val chosen = if (numberType.isNotBlank()) {
            numbers.firstOrNull { it.typeLabel.equals(numberType, ignoreCase = true) } ?: numbers.first()
        } else {
            numbers.firstOrNull { it.typeLabel.equals("mobile", ignoreCase = true) } ?: numbers.first()
        }

        return prepareCallWithConfirmation(contactName, chosen.number, chosen.typeLabel, userName)
    }

    private suspend fun prepareCallWithConfirmation(
        displayName: String,
        phoneNumber: String,
        numberLabel: String,
        userName: String
    ): CommandResult {
        val settings = preferencesRepository.getCurrentSettings()
        if (settings.confirmBeforeCall) {
            return CommandResult.NeedsConfirmation(
                spokenPrompt = "Ready to call $displayName on $numberLabel. Should I place the call?",
                title = "Call $displayName?",
                detail = "$phoneNumber ($numberLabel)",
                confirmLabel = "Place Call",
                commandId = id,
                onConfirm = { placeCallNow(displayName, phoneNumber, userName) }
            )
        }
        return placeCallNow(displayName, phoneNumber, userName)
    }

    private fun placeCallNow(displayName: String, phoneNumber: String, userName: String): CommandResult {
        lastDialedLabel = displayName
        lastDialedNumber = phoneNumber

        val hasCallPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val action = if (hasCallPermission) Intent.ACTION_CALL else Intent.ACTION_DIAL
        val intent = Intent(action, Uri.parse("tel:${Uri.encode(phoneNumber)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            context.startActivity(intent)
            if (hasCallPermission) {
                CommandResult.Success("Calling $displayName now, $userName.", commandId = id)
            } else {
                CommandResult.Success(
                    spokenResponse = "Opened the dialer for $displayName, $userName. Grant Phone permission in Self-Check for direct hands-free calling.",
                    commandId = id
                )
            }
        } catch (e: Exception) {
            CommandResult.Error("Couldn't start the call to $displayName: ${e.localizedMessage}", id)
        }
    }

    private data class PhoneContact(
        val name: String,
        val number: String,
        val typeLabel: String
    )

    private fun queryContacts(): List<PhoneContact> {
        val results = mutableListOf<PhoneContact>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.TYPE
        )
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                val typeIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.TYPE)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameIdx)?.trim().orEmpty()
                    val num = cursor.getString(numIdx)?.trim().orEmpty()
                    val type = if (typeIdx >= 0) cursor.getInt(typeIdx) else ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE
                    val label = when (type) {
                        ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE -> "mobile"
                        ContactsContract.CommonDataKinds.Phone.TYPE_HOME -> "home"
                        ContactsContract.CommonDataKinds.Phone.TYPE_WORK -> "work"
                        else -> "phone"
                    }
                    if (name.isNotEmpty() && num.isNotEmpty()) {
                        results.add(PhoneContact(name, num, label))
                    }
                }
            }
        }
        return results
    }
}
