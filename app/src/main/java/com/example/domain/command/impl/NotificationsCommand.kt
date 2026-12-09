package com.example.domain.command.impl

import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import com.example.service.NotificationBridge
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class NotificationsCommand @Inject constructor(
    private val notificationBridge: NotificationBridge
) : FridayCommand {

    override val id: String = "notifications"
    override val displayName: String = "Read & Reply Notifications"
    override val category: CommandCategory = CommandCategory.MESSAGES
    override val priority: Int = 92

    override val keywords: List<String> = listOf(
        "read notifications", "unread messages", "any notifications", "reply to notification", "reply saying"
    )

    override val examplePhrases: List<String> = listOf(
        "Read my notifications",
        "Read my WhatsApp notifications",
        "Reply saying on my way"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "notifications",
        description = "Read unread notifications (optionally filtered by app) or reply directly to a notification.",
        parameters = listOf(
            ToolParameterSpec("action", "string", "read or reply"),
            ToolParameterSpec("app", "string", "Optional app filter like WhatsApp, Gmail, Instagram", required = false),
            ToolParameterSpec("id", "string", "Notification ID or sender name to reply to", required = false),
            ToolParameterSpec("text", "string", "Reply text when action is reply", required = false)
        )
    )

    private val readRegex = Regex(
        "^(?:read|check|show|any|do i have)\\s+(?:my\\s+)?(?:unread\\s+)?(?:([a-z0-9\\s]+?)\\s+)?(?:notifications?|messages?)$"
    )
    private val replyRegex = Regex(
        "^reply(?:\\s+to\\s+(.+?))?\\s+(?:saying|with|:)\\s+(.+)$"
    )
    private val directReplyRegex = Regex(
        "^reply\\s+(.+)$"
    )

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        replyRegex.find(normalizedInput)?.let { m ->
            val target = m.groupValues[1].trim()
            val text = m.groupValues[2].trim()
            if (text.isNotBlank()) {
                return CommandMatch(
                    command = this,
                    params = mapOf("action" to "reply", "id" to target, "text" to text),
                    confidence = 0.93f,
                    summary = "Reply to notification"
                )
            }
        }
        directReplyRegex.find(normalizedInput)?.let { m ->
            val text = m.groupValues[1].trim()
            if (text.isNotBlank() && !text.startsWith("to ")) {
                return CommandMatch(
                    command = this,
                    params = mapOf("action" to "reply", "id" to "", "text" to text),
                    confidence = 0.91f,
                    summary = "Reply to latest notification"
                )
            }
        }

        readRegex.find(normalizedInput)?.let { m ->
            val appFilter = m.groupValues[1].trim()
            return CommandMatch(
                command = this,
                params = mapOf("action" to "read", "app" to appFilter),
                confidence = 0.93f,
                summary = if (appFilter.isNotBlank()) "Read $appFilter notifications" else "Read notifications"
            )
        }
        return null
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        if (!notificationBridge.isNotificationAccessEnabled()) {
            return CommandResult.Error(
                "Notification Access isn't enabled yet, $userName. Open Self-Check and tap Fix on Notification Listener.",
                id
            )
        }

        val action = params["action"] ?: "read"
        return if (action == "reply") {
            handleReply(params["id"].orEmpty(), params["text"].orEmpty(), userName)
        } else {
            handleRead(params["app"].orEmpty(), userName)
        }
    }

    private fun handleRead(appFilter: String, userName: String): CommandResult {
        val all = notificationBridge.notifications.value
        val filtered = if (appFilter.isNotBlank()) {
            all.filter {
                it.appLabel.contains(appFilter, ignoreCase = true) ||
                    it.packageName.contains(appFilter, ignoreCase = true)
            }
        } else {
            all
        }

        if (filtered.isEmpty()) {
            val scope = if (appFilter.isNotBlank()) "from $appFilter " else ""
            return CommandResult.Success("You're all caught up — no unread notifications ${scope}right now, $userName.", commandId = id)
        }

        val top = filtered.take(4)
        val summary = top.joinToString(". ") { item ->
            val snippet = item.text.take(90)
            "${item.appLabel} from ${item.title}: $snippet"
        }
        val extraCount = (filtered.size - top.size).coerceAtLeast(0)
        val tail = if (extraCount > 0) " Plus $extraCount more." else ""
        return CommandResult.Success(
            spokenResponse = "You have ${filtered.size} notifications, $userName. $summary.$tail",
            commandId = id
        )
    }

    private fun handleReply(targetId: String, replyText: String, userName: String): CommandResult {
        if (replyText.isBlank()) {
            return CommandResult.Error("What would you like me to reply, $userName?", id)
        }
        val active = notificationBridge.notifications.value
        val match = if (targetId.isNotBlank()) {
            active.firstOrNull {
                it.id == targetId ||
                    it.title.contains(targetId, ignoreCase = true) ||
                    it.appLabel.contains(targetId, ignoreCase = true)
            }
        } else {
            active.firstOrNull { it.canReply }
        }

        if (match == null || !match.canReply) {
            return CommandResult.Error("I couldn't find a notification that supports quick reply right now, $userName.", id)
        }

        return CommandResult.NeedsConfirmation(
            spokenPrompt = "Replying to ${match.title} on ${match.appLabel}: \"$replyText\". Send it?",
            title = "Reply to ${match.title}?",
            detail = "${match.appLabel}: \"$replyText\"",
            confirmLabel = "Send Reply",
            commandId = id,
            onConfirm = {
                notificationBridge.replyToNotification(match.id, replyText).fold(
                    onSuccess = { msg -> CommandResult.Success("$msg", commandId = id) },
                    onFailure = { err -> CommandResult.Error(err.localizedMessage ?: "Couldn't send reply.", id) }
                )
            }
        )
    }
}
