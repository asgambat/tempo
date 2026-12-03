package com.cappielloantonio.tempo.wear.companion

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.cappielloantonio.tempo.wear.R

/** Notifiche del companion: account applicato, conferma richiesta, esito dei download. */
class CompanionNotifier(private val context: Context) {

    fun applied(serverName: String?) = post(
        context.getString(R.string.companion_applied, serverName ?: context.getString(R.string.companion_watch))
    )

    fun askConfirmation(serverName: String?) = post(
        context.getString(R.string.companion_confirm, serverName ?: context.getString(R.string.companion_watch)),
        withActions = true,
    )

    fun message(text: String) = post(text)

    private fun post(text: String, withActions: Boolean = false) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) return

        val manager = NotificationManagerCompat.from(context)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.companion_channel), NotificationManager.IMPORTANCE_DEFAULT)
        )

        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)

        if (withActions) {
            builder.addAction(0, context.getString(R.string.companion_apply), action(CompanionActionReceiver.ACTION_APPLY))
            builder.addAction(0, context.getString(R.string.companion_ignore), action(CompanionActionReceiver.ACTION_IGNORE))
        }

        runCatching { manager.notify(NOTIFICATION_ID, builder.build()) }
    }

    private fun action(action: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        action.hashCode(),
        Intent(context, CompanionActionReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val CHANNEL = "wear_companion"
        private const val NOTIFICATION_ID = 4201
    }
}
