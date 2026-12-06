package com.victor.alarmasuave

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Recibe las alarmas exactas y arranca el servicio que hace sonar el audio. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        if (!Alarma.prefs(c).getBoolean(Alarma.K_ACTIVA, false)) return
        val modo = if (intent.action == Alarma.ACCION_FUERTE) SoundService.MODO_FUERTE else SoundService.MODO_SUAVE
        c.startForegroundService(Intent(c, SoundService::class.java).putExtra(SoundService.EXTRA_MODO, modo))
    }
}
