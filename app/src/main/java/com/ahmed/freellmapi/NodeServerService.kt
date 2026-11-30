package com.ahmed.freellmapi

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.io.File
import kotlin.concurrent.thread

/**
 * Foreground service that owns the Node.js server process.
 *
 * Checklist §ز (Mersal incident): the manifest declares
 * android:foregroundServiceType="dataSync" + FOREGROUND_SERVICE_DATA_SYNC,
 * and this service calls the 3-arg startForeground on API 29+. A static
 * ManifestGuardTest pins both facts.
 */
class NodeServerService : Service() {

    companion object {
        const val CHANNEL_ID = "freellmapi_server"
        private const val NOTIF_ID = 3001
        const val ACTION_STOP = "com.ahmed.freellmapi.STOP"

        fun start(context: Context) {
            ServerState.stopRequested = false
            ContextCompat.startForegroundService(
                context, Intent(context, NodeServerService::class.java)
            )
        }

        fun stop(context: Context) {
            ServerState.stopRequested = true
            context.startService(
                Intent(context, NodeServerService::class.java).setAction(ACTION_STOP)
            )
        }
    }

    @Volatile
    private var nodeProcess: Process? = null

    @Volatile
    private var worker: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopServer()
            return START_NOT_STICKY
        }
        startForegroundWithNotification()
        if (worker == null) {
            ServerState.phase = ServerState.Phase.STARTING
            ServerState.detail = ""
            worker = thread(name = "node-server", isDaemon = true) { runServer() }
        }
        return START_STICKY
    }

    private fun startForegroundWithNotification() {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, NodeServerService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_node)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text))
            .setContentIntent(openIntent)
            .addAction(0, getString(R.string.action_stop), stopIntent)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_ID, notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun runServer() {
        try {
            NodeRuntime.ensurePayload(this)
            NodeRuntime.ensureNativeLibs(this)
            val node = NodeRuntime.nodeBinary(this)
            check(node.exists()) { "Node runtime missing: ${node.absolutePath}" }
            val serverEntry = File(NodeRuntime.appDir(this), "server/dist/index.js")
            check(serverEntry.exists()) { "Server payload missing: ${serverEntry.absolutePath}" }

            val log = NodeRuntime.logFile(this)
            val builder = ProcessBuilder(
                node.absolutePath, serverEntry.absolutePath
            ).apply {
                directory(NodeRuntime.appDir(this@NodeServerService))
                environment().putAll(NodeRuntime.serverEnv(this@NodeServerService))
                redirectErrorStream(true)
                redirectOutput(ProcessBuilder.Redirect.appendTo(log))
            }
            val process = builder.start()
            nodeProcess = process
            val exit = process.waitFor()
            nodeProcess = null
            if (!ServerState.stopRequested) {
                ServerState.phase = ServerState.Phase.FAILED
                ServerState.detail = "Node exited (code $exit). See the log in the app screen."
            }
        } catch (t: Throwable) {
            if (!ServerState.stopRequested) {
                ServerState.phase = ServerState.Phase.FAILED
                ServerState.detail = t.message ?: t.toString()
            }
        } finally {
            worker = null
            if (ServerState.stopRequested) {
                ServerState.phase = ServerState.Phase.STOPPED
            }
            stopSelf()
        }
    }

    private fun stopServer() {
        ServerState.stopRequested = true
        nodeProcess?.let { p ->
            p.destroy()
            thread(name = "node-stop", isDaemon = true) {
                Thread.sleep(1500)
                if (p.isAlive) p.destroyForcibly()
            }
        }
        if (nodeProcess == null) {
            ServerState.phase = ServerState.Phase.STOPPED
            stopSelf()
        }
    }

    override fun onDestroy() {
        ServerState.stopRequested = true
        nodeProcess?.destroy()
        super.onDestroy()
    }
}
