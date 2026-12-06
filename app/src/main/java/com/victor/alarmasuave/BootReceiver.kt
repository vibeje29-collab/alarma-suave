package com.victor.alarmasuave

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Tras reiniciar el celular (o recuperar el permiso), vuelve a programar la alarma pendiente. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        val p = Alarma.prefs(c)
        if (!p.getBoolean(Alarma.K_ACTIVA, false)) return
        val disparo = p.getLong(Alarma.K_DISPARO, 0L)
        if (disparo > System.currentTimeMillis()) {
            Alarma.programar(c, disparo, p.getInt(Alarma.K_ANTES, 20))
        } else {
            p.edit().putBoolean(Alarma.K_ACTIVA, false).apply()
        }
    }
}
