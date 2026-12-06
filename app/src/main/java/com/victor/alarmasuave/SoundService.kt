package com.victor.alarmasuave

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator

/** Servicio en primer plano: reproduce el sonido suave que sube de volumen y luego la alarma fuerte. */
class SoundService : Service() {

    companion object {
        const val MODO_SUAVE = "suave"
        const val MODO_FUERTE = "fuerte"
        const val EXTRA_MODO = "modo"
        const val ACCION_APAGAR = "com.victor.alarmasuave.APAGAR"
        const val ACCION_DETENER_TODO = "com.victor.alarmasuave.DETENER_TODO"

        private const val CANAL_SUAVE = "suave"
        private const val CANAL_ALARMA = "alarma"
        private const val NOTI_SUAVE = 7
        private const val NOTI_FUERTE = 8

        private const val VOL_INICIAL = 0.05f
        private const val VOL_FINAL_SUAVE = 0.6f
        private const val MAX_TIMBRE_MS = 10 * 60_000L

        @Volatile
        var modoActual: String? = null
            private set
    }

    private var player: MediaPlayer? = null
    private val handler = Handler(Looper.getMainLooper())
    private var wake: PowerManager.WakeLock? = null
    private var vibrador: Vibrator? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACCION_DETENER_TODO -> { detener(); return START_NOT_STICKY }
            ACCION_APAGAR -> {
                if (modoActual == MODO_FUERTE) {
                    Alarma.prefs(this).edit().putBoolean(Alarma.K_ACTIVA, false).apply()
                }
                detener()
                return START_NOT_STICKY
            }
        }

        val modo = intent?.getStringExtra(EXTRA_MODO) ?: MODO_SUAVE
        crearCanales()
        val id = if (modo == MODO_FUERTE) NOTI_FUERTE else NOTI_SUAVE
        val noti = notificacion(modo)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(id, noti, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(id, noti)
        }
        if (modo == MODO_FUERTE) {
            getSystemService(NotificationManager::class.java).cancel(NOTI_SUAVE)
        }
        mantenerDespierto()
        modoActual = modo
        if (modo == MODO_FUERTE) sonarFuerte() else sonarSuave()
        return START_NOT_STICKY
    }

    private fun atributos(contenido: Int) = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(contenido)
        .build()

    private fun recursoSonido(): Int = when (Alarma.prefs(this).getString(Alarma.K_SONIDO, "lluvia")) {
        "olas" -> R.raw.olas
        "pajaros" -> R.raw.pajaros
        "rio" -> R.raw.rio
        else -> R.raw.lluvia
    }

    private fun reproducirRaw(res: Int, volumen: Float): MediaPlayer {
        val p = MediaPlayer()
        p.setAudioAttributes(atributos(AudioAttributes.CONTENT_TYPE_MUSIC))
        resources.openRawResourceFd(res).use { afd ->
            p.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
        }
        p.isLooping = true
        p.setVolume(volumen, volumen)
        p.prepare()
        p.start()
        return p
    }

    private fun sonarSuave() {
        pararAudio()
        player = reproducirRaw(recursoSonido(), VOL_INICIAL)

        val inicio = System.currentTimeMillis()
        val fin = Alarma.prefs(this).getLong(Alarma.K_DISPARO, inicio + 10 * 60_000L)
        val total = (fin - inicio).coerceAtLeast(60_000L).toFloat()

        val rampa = object : Runnable {
            override fun run() {
                val f = ((System.currentTimeMillis() - inicio) / total).coerceIn(0f, 1f)
                // Curva suave: sube lento al principio y más al final
                val v = VOL_INICIAL + (VOL_FINAL_SUAVE - VOL_INICIAL) * f * f
                player?.setVolume(v, v)
                if (f < 1f) handler.postDelayed(this, 3000)
            }
        }
        handler.post(rampa)
        // Por seguridad, si algo falla con la alarma fuerte, el suave se apaga solo después de un rato
        handler.postDelayed({ if (modoActual == MODO_SUAVE) detener() }, total.toLong() + MAX_TIMBRE_MS)
    }

    private fun sonarFuerte() {
        handler.removeCallbacksAndMessages(null)
        pararAudio()
        Alarma.prefs(this).edit().putBoolean(Alarma.K_ACTIVA, false).apply()

        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
        player = try {
            MediaPlayer().apply {
                setAudioAttributes(atributos(AudioAttributes.CONTENT_TYPE_SONIFICATION))
                setDataSource(this@SoundService, uri)
                isLooping = true
                setVolume(1f, 1f)
                prepare()
                start()
            }
        } catch (e: Exception) {
            // Si el tono del sistema no está disponible, usa el sonido elegido a todo volumen
            reproducirRaw(recursoSonido(), 1f)
        }

        vibrador = getSystemService(Vibrator::class.java)?.also {
            it.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 800, 600), 0),
                atributos(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            )
        }

        // Intenta abrir la pantalla de apagar (si Android lo bloquea, la notificación a pantalla completa lo hace)
        try {
            startActivity(Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }

        handler.postDelayed({ detener() }, MAX_TIMBRE_MS)
    }

    private fun mantenerDespierto() {
        if (wake?.isHeld == true) return
        wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "alarmasuave:sonido")
            .apply { acquire(45 * 60_000L) }
    }

    private fun pararAudio() {
        player?.let {
            try { it.stop() } catch (_: Exception) {}
            it.release()
        }
        player = null
    }

    private fun detener() {
        handler.removeCallbacksAndMessages(null)
        pararAudio()
        vibrador?.cancel()
        vibrador = null
        wake?.let { if (it.isHeld) it.release() }
        wake = null
        modoActual = null
        RingActivity.actual?.finish()
        stopForeground(Service.STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).apply {
            cancel(NOTI_SUAVE)
            cancel(NOTI_FUERTE)
        }
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        pararAudio()
        vibrador?.cancel()
        wake?.let { if (it.isHeld) it.release() }
        modoActual = null
        super.onDestroy()
    }

    private fun crearCanales() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CANAL_SUAVE, "Despertar suave", NotificationManager.IMPORTANCE_LOW).apply {
                setSound(null, null)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CANAL_ALARMA, "Alarma", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
    }

    private fun notificacion(modo: String): Notification {
        val fuerte = modo == MODO_FUERTE
        val apagar = PendingIntent.getService(
            this, 1, Intent(this, SoundService::class.java).setAction(ACCION_APAGAR),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val abrir = PendingIntent.getActivity(
            this, 2,
            Intent(this, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val icono = Icon.createWithResource(this, R.drawable.ic_noti)
        val b = Notification.Builder(this, if (fuerte) CANAL_ALARMA else CANAL_SUAVE)
            .setSmallIcon(R.drawable.ic_noti)
            .setContentTitle(if (fuerte) "¡Hora de despertar!" else "Despertando suave…")
            .setContentText(if (fuerte) "Toca para apagar la alarma" else "Sonido relajante subiendo poco a poco")
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_ALARM)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(abrir)
            .addAction(Notification.Action.Builder(icono, if (fuerte) "Apagar" else "Silenciar", apagar).build())
        if (fuerte) b.setFullScreenIntent(abrir, true)
        return b.build()
    }
}
