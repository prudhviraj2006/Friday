package com.friday.assistant.actions

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import com.friday.assistant.core.state.FridayStateHolder

data class ActionOutcome(
    val success: Boolean,
    val spokenReply: String
)

/**
 * Handles alarms, timers, and flashlight hardware controls with graceful fallbacks.
 */
class DeviceActions(context: Context) {

    private val appContext = context.applicationContext
    private val cameraManager = appContext.getSystemService(CameraManager::class.java)
    private var torchCallbackRegistered = false

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == findTorchCameraId()) {
                FridayStateHolder.setFlashlightOn(enabled)
            }
        }
    }

    fun registerTorchObserver() {
        if (torchCallbackRegistered) return
        val mgr = cameraManager ?: return
        try {
            mgr.registerTorchCallback(torchCallback, Handler(Looper.getMainLooper()))
            torchCallbackRegistered = true
        } catch (_: Exception) {
        }
    }

    fun unregisterTorchObserver() {
        if (!torchCallbackRegistered) return
        try {
            cameraManager?.unregisterTorchCallback(torchCallback)
        } catch (_: Exception) {
        }
        torchCallbackRegistered = false
    }

    fun setFlashlight(targetOn: Boolean?): ActionOutcome {
        val mgr = cameraManager
            ?: return ActionOutcome(false, "Camera hardware service is unavailable on this phone.")

        val cameraId = findTorchCameraId()
            ?: return ActionOutcome(false, "No flashlight was found on this device.")

        val desired = targetOn ?: !FridayStateHolder.state.value.isFlashlightOn

        return try {
            mgr.setTorchMode(cameraId, desired)
            FridayStateHolder.setFlashlightOn(desired)
            ActionOutcome(
                success = true,
                spokenReply = if (desired) "Flashlight turned on." else "Flashlight turned off."
            )
        } catch (e: Exception) {
            ActionOutcome(
                success = false,
                spokenReply = "Unable to toggle flashlight: ${e.message ?: "camera is in use"}."
            )
        }
    }

    fun setTimer(seconds: Int, label: String = "Friday Timer"): ActionOutcome {
        if (seconds <= 0) {
            return ActionOutcome(false, "Please specify a valid timer duration.")
        }

        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            if (intent.resolveActivity(appContext.packageManager) == null) {
                ActionOutcome(false, "No Clock app was found to set a timer.")
            } else {
                appContext.startActivity(intent)
                ActionOutcome(true, "Timer set for ${formatDuration(seconds)}.")
            }
        } catch (e: Exception) {
            ActionOutcome(false, "Could not set timer: ${e.message ?: "check Clock app permissions"}.")
        }
    }

    fun setAlarm(hour24: Int, minute: Int, label: String = "Friday Alarm"): ActionOutcome {
        if (hour24 !in 0..23 || minute !in 0..59) {
            return ActionOutcome(false, "Invalid alarm time.")
        }

        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour24)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        return try {
            if (intent.resolveActivity(appContext.packageManager) == null) {
                ActionOutcome(false, "No Clock app was found to set an alarm.")
            } else {
                appContext.startActivity(intent)
                ActionOutcome(true, "Setting an alarm for ${formatTime12h(hour24, minute)}.")
            }
        } catch (e: Exception) {
            ActionOutcome(false, "Could not set alarm: ${e.message ?: "check Clock app"}.")
        }
    }

    private fun findTorchCameraId(): String? {
        val mgr = cameraManager ?: return null
        return try {
            mgr.cameraIdList.firstOrNull { id ->
                val chars = mgr.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            } ?: mgr.cameraIdList.firstOrNull { id ->
                mgr.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun formatDuration(totalSeconds: Int): String {
        val hours = totalSeconds / 3600
        val mins = (totalSeconds % 3600) / 60
        val secs = totalSeconds % 60
        val parts = buildList {
            if (hours > 0) add("$hours ${if (hours == 1) "hour" else "hours"}")
            if (mins > 0) add("$mins ${if (mins == 1) "minute" else "minutes"}")
            if (secs > 0) add("$secs ${if (secs == 1) "second" else "seconds"}")
        }
        return parts.joinToString(" and ")
    }

    private fun formatTime12h(hour24: Int, minute: Int): String {
        val amPm = if (hour24 < 12) "AM" else "PM"
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return "%d:%02d %s".format(hour12, minute, amPm)
    }
}
