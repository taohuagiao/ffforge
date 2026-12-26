package com.taohua.ffforge.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.taohua.ffforge.MainActivity
import com.taohua.ffforge.R
import com.taohua.ffforge.core.AppState
import com.taohua.ffforge.core.FFForgeAppHost
import com.taohua.ffforge.core.ItemStatus
import com.taohua.ffforge.core.Lang
import com.taohua.ffforge.core.formatSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class CompressService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var runJob: Job? = null
    private var notificationJob: Job? = null

    private val manager by lazy {
        (application as FFForgeAppHost).manager
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                manager.requestCancel()
                if (runJob?.isActive != true) stopSelf()
            }
            else -> {
                startOngoing()
                if (runJob?.isActive != true) {
                    runJob = serviceScope.launch {
                        try {
                            manager.processQueue()
                        } finally {
                            finish()
                        }
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startOngoing() {
        val state = manager.state.value
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(
            this,
            ONGOING_ID,
            buildProgressNotification(state),
            type,
        )
        if (notificationJob?.isActive != true) {
            notificationJob = serviceScope.launch {
                manager.state.collect { current ->
                    if (current.isRunning) {
                        notifyIfAllowed(
                            ONGOING_ID,
                            buildProgressNotification(current),
                        )
                    }
                }
            }
        }
    }

    private fun finish() {
        notificationJob?.cancel()
        val state = manager.state.value
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        val processed = state.items.count {
            it.status == ItemStatus.DONE || it.status == ItemStatus.KEPT
        }
        if (processed > 0) {
            val saved = state.items
                .filter { it.status == ItemStatus.DONE }
                .sumOf { (it.resultBefore - it.resultAfter).coerceAtLeast(0L) }
            val savedLabel = if (saved > 0) {
                Lang.t(
                    "，节省 ${formatSize(saved)}",
                    ", saved ${formatSize(saved)}",
                )
            } else {
                ""
            }
            val text = Lang.t(
                "已处理 $processed 个文件$savedLabel",
                "Processed $processed ${if (processed == 1) "file" else "files"}$savedLabel",
            )
            val notification = NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_ffforge)
                .setContentTitle(Lang.t("FFForge 压缩完成", "FFForge compression complete"))
                .setContentText(text)
                .setOnlyAlertOnce(true)
                .setAutoCancel(true)
                .setContentIntent(contentIntent())
                .build()
            notifyIfAllowed(COMPLETE_ID, notification)
        }
        stopSelf()
    }

    private fun buildProgressNotification(state: AppState): Notification {
        val running = state.items.firstOrNull {
            it.status == ItemStatus.RUNNING
        }
        val remaining = state.items.count {
            it.status == ItemStatus.RUNNING || it.isRunnable
        }
        val text = if (running != null) {
            val stage = running.stage.ifBlank {
                Lang.t("压缩中", "Compressing")
            }
            Lang.t(
                "$stage · ${running.name} · 剩余 $remaining 个",
                "$stage · ${running.name} · $remaining remaining",
            )
        } else {
            Lang.t(
                "准备开始压缩 · 剩余 $remaining 个",
                "Preparing to compress · $remaining remaining",
            )
        }
        val percent = running?.progress?.let {
            (it * 100f).toInt().coerceIn(0, 100)
        }
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_ffforge)
            .setContentTitle(Lang.t("FFForge 正在压缩", "FFForge is compressing"))
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(contentIntent())
            .addAction(
                R.drawable.ic_stat_ffforge,
                Lang.t("取消", "Cancel"),
                cancelIntent(),
            )
        if (percent == null) {
            builder.setProgress(0, 0, true)
        } else {
            builder.setProgress(100, percent, false)
        }
        return builder.build()
    }

    private fun contentIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun cancelIntent(): PendingIntent {
        val intent = Intent(this, CompressService::class.java)
            .setAction(ACTION_CANCEL)
        return PendingIntent.getService(
            this,
            1,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun notifyIfAllowed(id: Int, notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            NotificationManagerCompat.from(this).notify(id, notification)
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            Lang.t("压缩任务", "Compression jobs"),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = Lang.t(
                "显示压缩进度和完成结果",
                "Shows compression progress and results",
            )
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(channel)
    }

    override fun onDestroy() {
        serviceScope.cancel()
        if (manager.state.value.isRunning) {
            manager.requestCancel()
        }
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.taohua.ffforge.action.START"
        const val ACTION_CANCEL = "com.taohua.ffforge.action.CANCEL"
        private const val CHANNEL_ID = "ffforge_compression"
        private const val ONGOING_ID = 1001
        private const val COMPLETE_ID = 1002
    }
}
