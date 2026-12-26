package com.rpgengine.app.ui.screens.chat

import android.app.*
import android.content.*
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.rpgengine.app.MainActivity
import com.rpgengine.app.RpgEngineApplication
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

// Only the current user-initiated turn outlives its screen. No replay on process restart.
class TurnRunner(private val app: Context? = null) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val jobs = mutableMapOf<String, Job>()
    private val active = MutableStateFlow<Map<String, ReplyEdit?>>(emptyMap())
    internal fun edit(id: String) = active.map { it[id] }.distinctUntilChanged()
    fun running(id: String) = active.map { it.containsKey(id) }.distinctUntilChanged()
    fun busy(id: String) = id in active.value
    internal fun draft(id: String, edit: ReplyEdit) { active.value = active.value + (id to edit) }
    fun stop(id: String) { jobs[id]?.cancel() }
    val current: String? get() = active.value.keys.lastOrNull()

    internal fun start(id: String, edit: ReplyEdit? = null, work: suspend () -> Unit) {
        if (busy(id)) return
        active.value = active.value + (id to edit)
        if (active.value.size == 1) {
            // Restricted devices can still complete the turn in the application scope.
            app?.let { ctx -> runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, TurnService::class.java)) } }
        }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                work()
            } finally {
                jobs.remove(id)
                active.value = active.value - id
                if (app != null && active.value.isEmpty()) app.stopService(Intent(app, TurnService::class.java))
            }
        }
        jobs[id] = job
        job.start()
    }
}

class TurnService : Service() {
    private val runner get() = (application as RpgEngineApplication).appContainer.turns
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val channel = "chat_turn"
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, "当前回复", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = Notification.Builder(this, channel)
            .setContentTitle("正在生成回复").setContentText("完成后自动结束")
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setOngoing(true).setContentIntent(open).setShowWhen(false).build()
        startForeground(721, notification)
        if (runner.current == null) stopSelf(startId)
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) { stopSelf() }
}
