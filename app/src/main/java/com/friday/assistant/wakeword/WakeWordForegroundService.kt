package com.friday.assistant.wakeword

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.friday.assistant.FridayApplication
import com.friday.assistant.MainActivity
import com.friday.assistant.R
import com.friday.assistant.core.AssistantCoordinator
import com.friday.assistant.core.haptics.FridayHaptics
import com.friday.assistant.core.security.EncryptedKeyStore
import com.friday.assistant.core.state.FridayStateHolder
import com.friday.assistant.core.state.MessageSender
import com.friday.assistant.core.state.WakeServiceStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Keeps wake-word detection active in a foreground service with a visible notification
 * and an explicit Stop action button. Pauses Porcupine while SpeechRecognizer holds the mic.
 */
class WakeWordForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var engine: WakeWordEngine? = null
    private var isForegroundStarted = false
    private var userRequestedActive = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                userRequestedActive = false
                stopServiceCleanly()
                return START_NOT_STICKY
            }
            ACTION_PAUSE_FOR_MIC -> {
                engine?.stop()
                return START_STICKY
            }
            ACTION_RESUME_WAKE -> {
                if (userRequestedActive) {
                    startListeningFlow()
                }
                return START_STICKY
            }
            ACTION_RESTART, ACTION_START, null -> {
                userRequestedActive = true
                startListeningFlow()
            }
        }
        return START_STICKY
    }

    private fun startListeningFlow() {
        if (!hasMicrophonePermission()) {
            userRequestedActive = false
            FridayStateHolder.updateWakeStatus(WakeServiceStatus.PausedNoMicPermission)
            stopServiceCleanly(preserveStatus = true)
            return
        }

        FridayStateHolder.updateWakeStatus(WakeServiceStatus.Starting)

        if (!isForegroundStarted) {
            try {
                val notification = buildNotification(
                    title = "Friday is starting…",
                    subtitle = "Preparing \"Hey Friday\" wake word listener"
                )
                val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
                isForegroundStarted = true
            } catch (e: SecurityException) {
                userRequestedActive = false
                FridayStateHolder.updateWakeStatus(
                    WakeServiceStatus.Error("Cannot start microphone service: ${e.message ?: "permission denied"}")
                )
                stopSelf()
                return
            }
        }

        val keyStore = EncryptedKeyStore(this)
        engine?.stop()
        val wakeEngine: WakeWordEngine = if (keyStore.getWakeEngineMode() == EncryptedKeyStore.ENGINE_PORCUPINE) {
            PorcupineWakeWordEngine(this, keyStore)
        } else {
            SherpaWakeWordEngine(this, keyStore)
        }
        engine = wakeEngine

        when (val result = wakeEngine.start(::handleWakeDetected)) {
            is WakeStartResult.Started -> {
                Log.i(TAG, "Wake word started: ${result.activeKeywordLabel}")
                FridayStateHolder.updateWakeStatus(WakeServiceStatus.Listening(result.activeKeywordLabel))
                updateNotification(
                    title = "Friday is listening",
                    subtitle = "Say \"${result.activeKeywordLabel}\" anytime"
                )
            }
            is WakeStartResult.NeedsSetup -> {
                Log.w(TAG, "Wake word needs setup: ${result.reason}")
                userRequestedActive = false
                FridayStateHolder.updateWakeStatus(WakeServiceStatus.NeedsSetup(result.reason))
                FridayStateHolder.appendCard(MessageSender.SYSTEM, result.reason, badge = "Wake Setup")
                stopServiceCleanly(preserveStatus = true)
            }
            is WakeStartResult.Error -> {
                Log.e(TAG, "Wake word error: ${result.message}")
                userRequestedActive = false
                FridayStateHolder.updateWakeStatus(WakeServiceStatus.Error(result.message))
                FridayStateHolder.appendCard(MessageSender.SYSTEM, result.message, badge = "Wake Error")
                stopServiceCleanly(preserveStatus = true)
            }
        }
    }

    private fun handleWakeDetected(keywordLabel: String) {
        serviceScope.launch {
            // Release AudioRecord cleanly and give AudioFlinger a moment before SpeechRecognizer opens mic.
            engine?.stop()
            delay(180L)
            FridayHaptics.doubleTick(this@WakeWordForegroundService)
            FridayStateHolder.emitWakeDetected(keywordLabel)

            updateNotification(
                title = "Friday is listening to you…",
                subtitle = "Speak your command"
            )

            AssistantCoordinator.getInstance(this@WakeWordForegroundService).startVoiceTurn(
                wakeLabel = keywordLabel,
                onCycleFinished = {
                    if (userRequestedActive) {
                        startListeningFlow()
                    }
                }
            )
        }
    }

    private fun stopServiceCleanly(preserveStatus: Boolean = false) {
        engine?.stop()
        engine = null
        if (!preserveStatus) {
            FridayStateHolder.updateWakeStatus(WakeServiceStatus.Stopped)
        }
        if (isForegroundStarted) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            isForegroundStarted = false
        }
        stopSelf()
    }

    private fun updateNotification(title: String, subtitle: String) {
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, buildNotification(title, subtitle))
    }

    private fun buildNotification(title: String, subtitle: String): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            REQ_OPEN_APP,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, WakeWordForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            REQ_STOP_SERVICE,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, FridayApplication.WAKE_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_friday)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(openPendingIntent)
            .addAction(0, getString(R.string.action_stop_listening), stopPendingIntent)
            .build()
    }

    private fun hasMicrophonePermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun onDestroy() {
        engine?.stop()
        engine = null
        serviceScope.cancel()
        if (FridayStateHolder.state.value.wakeStatus is WakeServiceStatus.Listening ||
            FridayStateHolder.state.value.wakeStatus is WakeServiceStatus.Starting
        ) {
            FridayStateHolder.updateWakeStatus(WakeServiceStatus.Stopped)
        }
        super.onDestroy()
    }

    companion object {
        private const val TAG = "WakeWordService"
        const val ACTION_START = "com.friday.assistant.action.START_WAKE"
        const val ACTION_STOP = "com.friday.assistant.action.STOP_WAKE"
        const val ACTION_RESTART = "com.friday.assistant.action.RESTART_WAKE"
        const val ACTION_PAUSE_FOR_MIC = "com.friday.assistant.action.PAUSE_FOR_MIC"
        const val ACTION_RESUME_WAKE = "com.friday.assistant.action.RESUME_WAKE"

        private const val NOTIFICATION_ID = 1001
        private const val REQ_OPEN_APP = 101
        private const val REQ_STOP_SERVICE = 102
    }
}

object WakeWordServiceController {

    fun isServiceActive(): Boolean {
        val status = FridayStateHolder.state.value.wakeStatus
        return status is WakeServiceStatus.Listening || status is WakeServiceStatus.Starting
    }

    fun start(context: Context) {
        sendForegroundAction(context, WakeWordForegroundService.ACTION_START)
    }

    fun stop(context: Context) {
        val intent = Intent(context, WakeWordForegroundService::class.java).apply {
            action = WakeWordForegroundService.ACTION_STOP
        }
        context.startService(intent)
    }

    fun pauseForManualSpeech(context: Context) {
        if (!isServiceActive()) return
        val intent = Intent(context, WakeWordForegroundService::class.java).apply {
            action = WakeWordForegroundService.ACTION_PAUSE_FOR_MIC
        }
        context.startService(intent)
    }

    fun resumeAfterManualSpeech(context: Context) {
        if (!isServiceActive()) return
        val intent = Intent(context, WakeWordForegroundService::class.java).apply {
            action = WakeWordForegroundService.ACTION_RESUME_WAKE
        }
        context.startService(intent)
    }

    fun restartIfActive(context: Context) {
        if (isServiceActive()) {
            sendForegroundAction(context, WakeWordForegroundService.ACTION_RESTART)
        }
    }

    private fun sendForegroundAction(context: Context, action: String) {
        val intent = Intent(context, WakeWordForegroundService::class.java).apply {
            this.action = action
        }
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (e: Exception) {
            val isBgRestriction = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                e is ForegroundServiceStartNotAllowedException
            val message = if (isBgRestriction) {
                "Android blocked starting the mic service from background. Open Friday to start."
            } else {
                e.message ?: "Unable to start wake word service."
            }
            FridayStateHolder.updateWakeStatus(WakeServiceStatus.Error(message))
        }
    }
}
