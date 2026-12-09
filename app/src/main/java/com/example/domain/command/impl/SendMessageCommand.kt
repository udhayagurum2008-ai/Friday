package com.example.domain.command.impl

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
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
class SendMessageCommand @Inject constructor(
    @ApplicationContext private val context: Context,
    private val historyRepository: FridayHistoryRepository
) : FridayCommand {

    override val id: String = "send_message"
    override val displayName: String = "SMS & WhatsApp"
    override val category: CommandCategory = CommandCategory.MESSAGES
    override val priority: Int = 94

    override val keywords: List<String> = listOf(
        "send message", "send sms", "text", "whatsapp", "message"
    )

    override val examplePhrases: List<String> = listOf(
        "Send WhatsApp to Amma saying reached safely",
        "Text Rahul I will be there in 10 minutes",
        "Send SMS to Mom saying call me back"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "send_message",
        description = "Send an SMS or WhatsApp message to a contact. Always reads back and confirms with the user before sending.",
        parameters = listOf(
            ToolParameterSpec("app", "string", "sms or whatsapp"),
            ToolParameterSpec("contact", "string", "Recipient name, nickname, or phone number"),
            ToolParameterSpec("text", "string", "Exact message body to send")
        )
    )

    private val whatsappToRegex = Regex(
        "^(?:send\\s+(?:a\\s+)?)?whatsapp\\s+(?:message\\s+)?(?:to\\s+)?(.+?)\\s+(?:saying|that|:|message)\\s+(.+)$"
    )
    private val smsToRegex = Regex(
        "^(?:send\\s+(?:an?\\s+)?(?:sms|text|message)\\s+to|text|message)\\s+(.+?)\\s+(?:on\\s+(whatsapp|sms)\\s+)?(?:saying|that|:)\\s+(.+)$"
    )
    private val shortTextRegex = Regex(
        "^(?:text|whatsapp)\\s+([a-z0-9+]+)\\s+(.+)$"
    )

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        whatsappToRegex.find(normalizedInput)?.let { m ->
            return CommandMatch(
                command = this,
                params = mapOf(
                    "app" to "whatsapp",
                    "contact" to m.groupValues[1].trim(),
                    "text" to m.groupValues[2].trim()
                ),
                confidence = 0.95f,
                summary = "WhatsApp ${m.groupValues[1].trim()}"
            )
        }

        smsToRegex.find(normalizedInput)?.let { m ->
            val contact = m.groupValues[1].trim()
            val explicitApp = m.groupValues[2].trim().ifBlank {
                if (normalizedInput.contains("whatsapp")) "whatsapp" else "sms"
            }
            val text = m.groupValues[3].trim()
            return CommandMatch(
                command = this,
                params = mapOf("app" to explicitApp, "contact" to contact, "text" to text),
                confidence = 0.94f,
                summary = "${explicitApp.uppercase()} $contact"
            )
        }

        shortTextRegex.find(normalizedInput)?.let { m ->
            val app = if (normalizedInput.startsWith("whatsapp")) "whatsapp" else "sms"
            val contact = m.groupValues[1].trim()
            val body = m.groupValues[2].trim()
            if (contact !in setOf("message", "to", "a", "my") && body.isNotBlank()) {
                return CommandMatch(
                    command = this,
                    params = mapOf("app" to app, "contact" to contact, "text" to body),
                    confidence = 0.87f,
                    summary = "${app.uppercase()} $contact"
                )
            }
        }
        return null
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        val app = params["app"]?.lowercase()?.trim().orEmpty().ifBlank { "sms" }
        val rawContact = params["contact"]?.trim().orEmpty()
        val body = params["text"]?.trim().orEmpty()

        if (rawContact.isBlank() || body.isBlank()) {
            return CommandResult.Error("Tell me who to message and what you'd like to say, $userName.", id)
        }

        val resolved = resolveRecipient(rawContact)
            ?: return CommandResult.Error(
                "I couldn't find a phone number for $rawContact, $userName. Check Contacts permission in Self-Check or add a nickname.",
                id
            )

        val (recipientLabel, phoneNumber) = resolved
        val channelLabel = if (app == "whatsapp") "WhatsApp" else "SMS"

        // Mandatory safety confirmation with read-back before sending any message!
        return CommandResult.NeedsConfirmation(
            spokenPrompt = "Sending $channelLabel to $recipientLabel: \"$body\". Should I send it?",
            title = "Send $channelLabel to $recipientLabel?",
            detail = "To: $phoneNumber\nMessage: \"$body\"",
            confirmLabel = "Send $channelLabel",
            commandId = id,
            onConfirm = {
                if (app == "whatsapp") {
                    sendViaWhatsApp(recipientLabel, phoneNumber, body, userName)
                } else {
                    sendViaSms(recipientLabel, phoneNumber, body, userName)
                }
            }
        )
    }

    private fun sendViaSms(
        recipientLabel: String,
        phoneNumber: String,
        body: String,
        userName: String
    ): CommandResult {
        val hasSmsPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.SEND_SMS
        ) == PackageManager.PERMISSION_GRANTED

        if (hasSmsPerm) {
            return try {
                val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.getSystemService(SmsManager::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault()
                } ?: return CommandResult.Error("SMS service unavailable on this device.", id)

                val parts = smsManager.divideMessage(body)
                if (parts.size > 1) {
                    smsManager.sendMultipartTextMessage(phoneNumber, null, parts, null, null)
                } else {
                    smsManager.sendTextMessage(phoneNumber, null, body, null, null)
                }
                CommandResult.Success("SMS sent to $recipientLabel, $userName.", commandId = id)
            } catch (e: Exception) {
                CommandResult.Error("Couldn't send SMS: ${e.localizedMessage}", id)
            }
        }

        // Graceful fallback to SMS composer when SEND_SMS is not granted
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${Uri.encode(phoneNumber)}")).apply {
            putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            CommandResult.Success(
                "Opened your SMS app with the message for $recipientLabel ready to send, $userName.",
                commandId = id
            )
        } catch (e: Exception) {
            CommandResult.Error("Couldn't open SMS app: ${e.localizedMessage}", id)
        }
    }

    private fun sendViaWhatsApp(
        recipientLabel: String,
        phoneNumber: String,
        body: String,
        userName: String
    ): CommandResult {
        val cleanedDigits = phoneNumber.filter { it.isDigit() }
        val uri = Uri.parse("https://api.whatsapp.com/send?phone=$cleanedDigits&text=${Uri.encode(body)}")
        val waPkg = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pkg ->
            runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            if (waPkg != null) setPackage(waPkg)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            CommandResult.Success(
                "Opened WhatsApp chat with $recipientLabel and pre-filled your message, $userName.",
                commandId = id
            )
        } catch (e: Exception) {
            CommandResult.Error("Couldn't open WhatsApp: ${e.localizedMessage}", id)
        }
    }

    private suspend fun resolveRecipient(query: String): Pair<String, String>? {
        val digitsOnly = query.filter { it.isDigit() || it == '+' }
        if (digitsOnly.length >= 6 && digitsOnly.count { it.isDigit() } >= query.count { it.isLetterOrDigit() } - 1) {
            return digitsOnly to digitsOnly
        }

        val nicknames = historyRepository.getAllNicknames()
        val nickMatch = FuzzyMatcher.findBestMatch(query, nicknames) { it.nickname }
        val searchName = if (nickMatch != null && nickMatch.second >= 0.80f) {
            val nick = nickMatch.first
            if (nick.phoneNumber.isNotBlank()) {
                return "${nick.nickname.replaceFirstChar { it.uppercase() }} (${nick.contactName})" to nick.phoneNumber
            }
            nick.contactName
        } else {
            query
        }

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }

        val contacts = mutableListOf<Pair<String, String>>()
        runCatching {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                null,
                null,
                null
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameIdx)?.trim().orEmpty()
                    val num = cursor.getString(numIdx)?.trim().orEmpty()
                    if (name.isNotEmpty() && num.isNotEmpty()) contacts.add(name to num)
                }
            }
        }

        val best = FuzzyMatcher.findBestMatch(searchName, contacts) { it.first } ?: return null
        return if (best.second >= 0.52f) best.first else null
    }
}
