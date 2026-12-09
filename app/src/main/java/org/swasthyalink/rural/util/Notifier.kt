package org.swasthyalink.rural.util

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.swasthyalink.rural.MainActivity
import org.swasthyalink.rural.R
import java.util.concurrent.atomic.AtomicInteger

class Notifier(private val context: Context) {
    private val ids = AtomicInteger(100)

    init {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH_URGENT, "Urgent referrals", NotificationManager.IMPORTANCE_HIGH))
            nm.createNotificationChannel(NotificationChannel(CH_UPDATES, "Referral updates", NotificationManager.IMPORTANCE_DEFAULT))
            nm.createNotificationChannel(NotificationChannel(CH_MESH, "Offline mesh", NotificationManager.IMPORTANCE_LOW))
        }
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun alert(title: String, text: String, urgent: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val n = NotificationCompat.Builder(context, if (urgent) CH_URGENT else CH_UPDATES)
            .setSmallIcon(R.drawable.ic_stat_mesh)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(if (urgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(openApp())
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(ids.incrementAndGet(), n)
        } catch (_: SecurityException) {
        }
    }

    fun meshNotification(text: String): Notification =
        NotificationCompat.Builder(context, CH_MESH)
            .setSmallIcon(R.drawable.ic_stat_mesh)
            .setContentTitle("SwasthyaLink offline mesh is on")
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(openApp())
            .build()

    companion object {
        const val CH_URGENT = "urgent"
        const val CH_UPDATES = "updates"
        const val CH_MESH = "mesh"
        const val MESH_NOTIFICATION_ID = 1
    }
}
