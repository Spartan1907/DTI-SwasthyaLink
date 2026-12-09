package org.swasthyalink.rural.mesh

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import org.swasthyalink.rural.SwasthyaApp
import org.swasthyalink.rural.util.Notifier

/** Keeps the mesh alive while the screen is off so this phone keeps relaying. */
class MeshService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as SwasthyaApp
        if (intent?.action == ACTION_STOP) {
            app.mesh.stop()
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!MeshPermissions.hasAll(this) || app.repo.profile.value == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        ServiceCompat.startForeground(
            this,
            Notifier.MESH_NOTIFICATION_ID,
            app.notifier.meshNotification("Carrying healthcare messages with nearby phones"),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
        )
        app.mesh.start()
        return START_STICKY
    }

    override fun onDestroy() {
        (application as SwasthyaApp).mesh.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val ACTION_STOP = "org.swasthyalink.rural.STOP_MESH"

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, MeshService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, MeshService::class.java).setAction(ACTION_STOP))
        }
    }
}
