package com.victor.alarmasuave

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import java.util.Calendar

/** Guarda y programa la alarma. Usa alarmas exactas tipo "reloj" de Android,
 *  que suenan aunque el celular esté bloqueado o suspendido. */
object Alarma {
    const val ACCION_SUAVE = "com.victor.alarmasuave.SUAVE"
    const val ACCION_FUERTE = "com.victor.alarmasuave.FUERTE"

    const val K_ACTIVA = "activa"
    const val K_HORA = "hora"
    const val K_MINUTO = "minuto"
    const val K_ANTES = "antes"
    const val K_SONIDO = "sonido"
    const val K_DISPARO = "disparo"

    /** Preferencias en almacenamiento disponible incluso antes de desbloquear tras un reinicio. */
    fun prefs(c: Context): SharedPreferences =
        c.createDeviceProtectedStorageContext().getSharedPreferences("alarma", Context.MODE_PRIVATE)

    fun proximaHora(hora: Int, minuto: Int): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hora)
            set(Calendar.MINUTE, minuto)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= System.currentTimeMillis() + 1000) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    fun puedeProgramarExacta(c: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        return c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    }

    private fun pendiente(c: Context, accion: String, codigo: Int): PendingIntent =
        PendingIntent.getBroadcast(
            c, codigo,
            Intent(c, AlarmReceiver::class.java).setAction(accion),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    /** Programa el inicio del sonido suave y la alarma oficial. Devuelve false si falta permiso. */
    fun programar(c: Context, disparo: Long, minutosAntes: Int): Boolean {
        val am = c.getSystemService(AlarmManager::class.java)
        val mostrar = PendingIntent.getActivity(
            c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val inicioSuave = maxOf(disparo - minutosAntes * 60_000L, System.currentTimeMillis() + 2000)
        return try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(inicioSuave, mostrar), pendiente(c, ACCION_SUAVE, 10))
            am.setAlarmClock(AlarmManager.AlarmClockInfo(disparo, mostrar), pendiente(c, ACCION_FUERTE, 11))
            true
        } catch (e: SecurityException) {
            false
        }
    }

    fun cancelar(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        am.cancel(pendiente(c, ACCION_SUAVE, 10))
        am.cancel(pendiente(c, ACCION_FUERTE, 11))
        prefs(c).edit().putBoolean(K_ACTIVA, false).apply()
        c.startService(Intent(c, SoundService::class.java).setAction(SoundService.ACCION_DETENER_TODO))
    }
}
