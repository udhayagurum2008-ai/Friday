package com.example.domain.command.impl

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import com.example.domain.command.CommandCategory
import com.example.domain.command.CommandMatch
import com.example.domain.command.CommandResult
import com.example.domain.command.FridayCommand
import com.example.domain.command.ToolDescriptor
import com.example.domain.command.ToolParameterSpec
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FlashlightCommand @Inject constructor(
    @ApplicationContext private val context: Context
) : FridayCommand {

    override val id: String = "toggle_flashlight"
    override val displayName: String = "Flashlight"
    override val category: CommandCategory = CommandCategory.DEVICE
    override val priority: Int = 95

    override val keywords: List<String> = listOf(
        "flashlight", "torch", "flash"
    )

    override val examplePhrases: List<String> = listOf(
        "Turn on flashlight",
        "Turn off flashlight",
        "Torch on",
        "Toggle flashlight"
    )

    override val toolDescriptor: ToolDescriptor = ToolDescriptor(
        name = "toggle_setting",
        description = "Turn the device flashlight (torch) on, off, or toggle it.",
        parameters = listOf(
            ToolParameterSpec("setting", "string", "flashlight"),
            ToolParameterSpec("state", "string", "on, off, or toggle")
        )
    )

    private val _isTorchOn = MutableStateFlow(false)
    val isTorchOn: StateFlow<Boolean> = _isTorchOn.asStateFlow()

    private val cameraManager: CameraManager? =
        runCatching { context.getSystemService(CameraManager::class.java) }.getOrNull()

    init {
        runCatching {
            cameraManager?.registerTorchCallback(
                object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                        _isTorchOn.value = enabled
                    }
                },
                null
            )
        }
    }

    fun hasFlashHardware(): Boolean = findTorchCameraId() != null

    private fun findTorchCameraId(): String? {
        val manager = cameraManager ?: return null
        return runCatching {
            manager.cameraIdList.firstOrNull { id ->
                val chars = manager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        }.getOrNull()
    }

    override fun parse(normalizedInput: String, rawInput: String): CommandMatch? {
        val hasKeyword = normalizedInput.contains("flashlight") || normalizedInput.contains("torch")
        if (!hasKeyword) return null

        val state = when {
            normalizedInput.contains("off") || normalizedInput.contains("disable") ||
                normalizedInput.contains("stop") || normalizedInput.contains("band") ||
                normalizedInput.contains("niruthu") -> "off"
            normalizedInput.contains("on") || normalizedInput.contains("enable") ||
                normalizedInput.contains("start") || normalizedInput.contains("podu") ||
                normalizedInput.contains("chalao") || normalizedInput.contains("jalao") -> "on"
            else -> "toggle"
        }

        return CommandMatch(
            command = this,
            params = mapOf("state" to state),
            confidence = if (state == "toggle") 0.94f else 0.97f,
            summary = "Flashlight $state"
        )
    }

    override suspend fun execute(params: Map<String, String>, userName: String): CommandResult {
        val manager = cameraManager
            ?: return CommandResult.Error("Camera service isn't available on this device.", id)
        val cameraId = findTorchCameraId()
            ?: return CommandResult.Error("This device doesn't have a camera flashlight, $userName.", id)

        val desired = when (params["state"]) {
            "on" -> true
            "off" -> false
            else -> !_isTorchOn.value
        }

        return try {
            manager.setTorchMode(cameraId, desired)
            _isTorchOn.value = desired
            val msg = if (desired) "Flashlight is on, $userName." else "Flashlight turned off, $userName."
            CommandResult.Success(msg, commandId = id)
        } catch (e: Exception) {
            CommandResult.Error("Couldn't toggle flashlight: ${e.localizedMessage ?: "hardware busy"}", id)
        }
    }
}
