package com.friday.assistant

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class FridayApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        createWakeWordNotificationChannel()
    }

    private fun createWakeWordNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                WAKE_CHANNEL_ID,
                getString(R.string.notification_channel_wake_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_wake_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val WAKE_CHANNEL_ID = "friday_wake_word_channel"
    }
}
