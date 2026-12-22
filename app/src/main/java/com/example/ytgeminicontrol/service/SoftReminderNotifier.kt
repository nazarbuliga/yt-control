package com.example.ytgeminicontrol.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.ytgeminicontrol.R
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Posts non-intrusive 5-minute soft reminders before main or short-form daily limits expire.
 * Falls back to a short [Toast] if `POST_NOTIFICATIONS` is not granted on Android 13+.
 */
@Singleton
class SoftReminderNotifier @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    fun notifyMainLimitReminder(minutesLeft: Int, languageTag: String = "") {
        val localized = resolveLocalizedContext(languageTag)
        val clamped = minutesLeft.coerceAtLeast(1)
        val title = localized.getString(R.string.reminder_main_limit_title)
        val body = localized.getString(R.string.reminder_main_limit_body, clamped)
        postReminder(
            notificationId = MAIN_REMINDER_NOTIFICATION_ID,
            title = title,
            body = body,
            localizedContext = localized
        )
    }

    fun notifyShortFormReminder(minutesLeft: Int, languageTag: String = "") {
        val localized = resolveLocalizedContext(languageTag)
        val clamped = minutesLeft.coerceAtLeast(1)
        val title = localized.getString(R.string.reminder_short_form_title)
        val body = localized.getString(R.string.reminder_short_form_body, clamped)
        postReminder(
            notificationId = SHORT_FORM_REMINDER_NOTIFICATION_ID,
            title = title,
            body = body,
            localizedContext = localized
        )
    }

    private fun postReminder(
        notificationId: Int,
        title: String,
        body: String,
        localizedContext: Context
    ) {
        if (!canPostNotification()) {
            showToastFallback("$title: $body")
            return
        }

        ensureChannel(localizedContext)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                showToastFallback("$title: $body")
                return
            }
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            showToastFallback("$title: $body")
        } catch (_: Exception) {
            showToastFallback("$title: $body")
        }
    }

    private fun canPostNotification(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun ensureChannel(localizedContext: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            localizedContext.getString(R.string.reminder_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setSound(null, null)
            enableVibration(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun showToastFallback(message: String) {
        mainHandler.post {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    private fun resolveLocalizedContext(languageTag: String): Context {
        val effectiveTag = languageTag.trim().ifBlank {
            runCatching {
                AppCompatDelegate.getApplicationLocales()
                    .toLanguageTags()
                    .substringBefore(',')
                    .trim()
            }.getOrDefault("")
        }
        if (effectiveTag.isBlank()) return context
        val config = Configuration(context.resources.configuration)
        config.setLocale(Locale.forLanguageTag(effectiveTag))
        return context.createConfigurationContext(config)
    }

    companion object {
        const val CHANNEL_ID = "focus_reminders"
        private const val MAIN_REMINDER_NOTIFICATION_ID = 2001
        private const val SHORT_FORM_REMINDER_NOTIFICATION_ID = 2002
    }
}
