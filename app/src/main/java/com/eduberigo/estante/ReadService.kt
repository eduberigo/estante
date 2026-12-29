package com.eduberigo.estante

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Mantém a leitura das páginas viva com o tablet bloqueado ou outro app na frente: serviço em primeiro plano + processador
 * acordado. Se o Android fechar o app mesmo assim, ele religa o serviço e a leitura continua de onde estava.
 */
class ReadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var lock: PowerManager.WakeLock? = null
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notif(text: String, s: PageRead.Step.Working?): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHAN) == null) nm.createNotificationChannel(NotificationChannel(CHAN, "Leitura das páginas", NotificationManager.IMPORTANCE_LOW))
        val b = Notification.Builder(this, CHAN)
            .setSmallIcon(R.drawable.ic_file)
            .setContentTitle("Leitura das páginas")
            .setContentText(text)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(s != null)
            .setOnlyAlertOnce(true)
        if (s != null) {
            b.setProgress(s.total, s.done, s.total == 0)
            b.addAction(Notification.Action.Builder(null, "Parar", PendingIntent.getService(this, 1, Intent(this, ReadService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)).build())
        }
        return b.build()
    }

    private fun text(s: PageRead.Step.Working) = if (s.total == 0) s.text else "${s.done} de ${s.total}" + if (s.left.isEmpty()) "" else " • faltam ${s.left}"

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(ID, notif("Preparando…", PageRead.Step.Working("")))
        } catch (e: Exception) {   // o Android não deixou religar sozinho: fica o botão "Continuar" na tela
            android.util.Log.w("Estante", "leitura em primeiro plano", e)
        }
        if (intent?.action == STOP) PageRead.stop()
        // Sem intent: o Android fechou o app e está religando o serviço.
        else if (PageRead.step !is PageRead.Step.Working) PageRead.resume(applicationContext, fromService = true)
        if (lock == null) lock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "estante:leitura").apply { setReferenceCounted(false); acquire() }
        if (!watching) { watching = true; scope.launch { watch() } }
        return START_STICKY
    }

    private suspend fun watch() {
        val nm = getSystemService(NotificationManager::class.java)
        var last = ""
        while (true) {
            val s = PageRead.step
            if (s !is PageRead.Step.Working) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                if (s is PageRead.Step.Done) nm.notify(ID + 1, notif(s.text.substringBefore('\n'), null))
                stopSelf()
                return
            }
            val t = text(s)
            if (t != last) { last = t; nm.notify(ID, notif(t, s)) }
            delay(3000)
        }
    }

    override fun onDestroy() {
        lock?.let { if (it.isHeld) it.release() }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHAN = "leitura"
        private const val ID = 21
        private const val STOP = "parar"

        fun start(ctx: Context) = ctx.startForegroundService(Intent(ctx, ReadService::class.java))
    }
}

/** O que estava sendo lido, para continuar depois que o Android fecha o app, e quais arquivos podem ter causado isso. */
object ReadState {
    class Active(val card: Boolean, val dirs: List<File>)

    private fun active(ctx: Context) = File(ctx.filesDir, "leitura-ativa.json")
    private fun nowFile(ctx: Context) = File(ctx.filesDir, "leitura-agora.txt")
    private fun suspectFile(ctx: Context) = File(ctx.filesDir, "leitura-suspeitos.tsv")
    private val now = LinkedHashSet<String>()

    /** Arquivos que estavam abertos nas duas vezes ou mais em que o app fechou: não são lidos de novo. */
    @Volatile var suspects: Set<String> = emptySet()
        private set

    fun load(ctx: Context): Active? = try {
        val o = JSONObject(active(ctx).readText())
        val a = o.getJSONArray("pastas")
        Active(o.getBoolean("cartao"), (0 until a.length()).map { File(a.getString(it)) })
    } catch (_: Exception) {
        null
    }

    fun begin(ctx: Context, card: Boolean, dirs: List<File>) {
        val count = HashMap<String, Int>()
        try {
            val f = suspectFile(ctx)
            if (f.exists()) f.forEachLine { l -> l.split('\t').let { if (it.size == 2) count[it[0]] = it[1].toIntOrNull() ?: 0 } }
            val open = nowFile(ctx).takeIf { it.exists() }?.readLines().orEmpty().filter { it.isNotBlank() }
            if (open.isNotEmpty()) {
                open.forEach { count[it] = (count[it] ?: 0) + 1 }
                f.writeText(count.entries.joinToString("") { "${it.key}\t${it.value}\n" })
            }
        } catch (_: Exception) {
        }
        suspects = count.filterValues { it >= 2 }.keys
        synchronized(now) { now.clear(); save(ctx) }
        active(ctx).writeText(JSONObject().put("cartao", card).put("pastas", JSONArray(dirs.map { it.path })).toString())
    }

    /** Terminou ou foi parada pelo botão. */
    fun end(ctx: Context) {
        active(ctx).delete()
        synchronized(now) { now.clear(); save(ctx) }
    }

    private fun save(ctx: Context) = try { nowFile(ctx).writeText(now.joinToString("\n")) } catch (_: Exception) { }

    fun <T> reading(ctx: Context, path: String, block: () -> T): T {
        synchronized(now) { now.add(path); save(ctx) }
        try { return block() } finally { synchronized(now) { now.remove(path); save(ctx) } }
    }

    private fun why(r: Int) = when (r) {
        ApplicationExitInfo.REASON_ANR -> "o app ficou sem responder"
        ApplicationExitInfo.REASON_CRASH -> "erro no app"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "erro ao abrir um arquivo (código nativo)"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "faltou memória no tablet"
        ApplicationExitInfo.REASON_SIGNALED -> "o Android fechou o app em segundo plano"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "o Android fechou o app por uso de bateria"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "o app foi fechado na tela de recentes ou nas configurações"
        ApplicationExitInfo.REASON_USER_STOPPED -> "o usuário do tablet foi trocado"
        ApplicationExitInfo.REASON_EXIT_SELF -> "o app saiu sozinho"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "outro componente do Android fechou"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "mudou uma permissão do app"
        else -> "o Android fechou o app"
    }

    private fun exits(ctx: Context): List<ApplicationExitInfo> = try {
        ctx.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 16)
    } catch (_: Exception) {
        emptyList()
    }

    private fun time(t: Long, p: String) = SimpleDateFormat(p, Locale("pt", "BR")).format(Date(t))

    /** Quando e por que o app fechou pela última vez, para a tela. */
    fun lastExit(ctx: Context): String = exits(ctx).firstOrNull()?.let { "O app fechou em ${time(it.timestamp, "dd/MM 'às' HH:mm")}: ${why(it.reason)}." } ?: ""

    /** Tudo o que o Android registrou sobre as vezes em que o app fechou; vai junto no zip da leitura. */
    fun report(ctx: Context): String = buildString {
        append("versao\t${ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName}\nandroid\t${android.os.Build.VERSION.SDK_INT}\n")
        for (e in exits(ctx)) append("${time(e.timestamp, "yyyy-MM-dd HH:mm:ss")}\t${e.reason}\t${why(e.reason)}\timportancia ${e.importance}\tstatus ${e.status}\tpss ${e.pss} kB\t${e.description.orEmpty().replace(Regex("\\s+"), " ")}\n")
        suspectFile(ctx).takeIf { it.exists() }?.let { append("\nabertos quando fechou:\n").append(it.readText()) }
    }
}
