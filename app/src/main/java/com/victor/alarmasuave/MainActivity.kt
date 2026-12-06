package com.victor.alarmasuave

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateFormat
import android.view.View
import android.widget.Button
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.TimePicker
import android.widget.Toast
import java.util.Date

class MainActivity : Activity() {

    private lateinit var hora: TimePicker
    private lateinit var minutos: RadioGroup
    private lateinit var sonido: RadioGroup
    private lateinit var estado: TextView
    private lateinit var permisos: TextView
    private lateinit var probar: TextView
    private var prueba: MediaPlayer? = null

    /** Un permiso que falta: texto para Victor, si es obligatorio, y cómo arreglarlo. */
    private data class Falta(val texto: String, val obligatorio: Boolean, val arreglar: () -> Unit)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        hora = findViewById(R.id.hora)
        minutos = findViewById(R.id.minutos)
        sonido = findViewById(R.id.sonido)
        estado = findViewById(R.id.estado)
        permisos = findViewById(R.id.permisos)
        probar = findViewById(R.id.probar)

        val p = Alarma.prefs(this)
        hora.setIs24HourView(DateFormat.is24HourFormat(this))
        hora.hour = p.getInt(Alarma.K_HORA, 6)
        hora.minute = p.getInt(Alarma.K_MINUTO, 0)
        minutos.check(if (p.getInt(Alarma.K_ANTES, 20) == 10) R.id.min10 else R.id.min20)
        sonido.check(
            when (p.getString(Alarma.K_SONIDO, "lluvia")) {
                "olas" -> R.id.sOlas
                "pajaros" -> R.id.sPajaros
                "rio" -> R.id.sRio
                else -> R.id.sLluvia
            }
        )

        sonido.setOnCheckedChangeListener { _, _ ->
            Alarma.prefs(this).edit().putString(Alarma.K_SONIDO, sonidoElegido()).apply()
            if (prueba != null) { pararPrueba(); empezarPrueba() }
        }
        probar.setOnClickListener { if (prueba == null) empezarPrueba() else pararPrueba() }
        permisos.setOnClickListener { faltantes().firstOrNull()?.arreglar?.invoke() }
        findViewById<Button>(R.id.activar).setOnClickListener { activar() }
        findViewById<Button>(R.id.cancelar).setOnClickListener {
            Alarma.cancelar(this)
            actualizarEstado()
            Toast.makeText(this, "Alarma cancelada", Toast.LENGTH_SHORT).show()
        }

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        actualizarEstado()
    }

    override fun onPause() {
        pararPrueba()
        super.onPause()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        actualizarEstado()
    }

    private fun sonidoElegido() = when (sonido.checkedRadioButtonId) {
        R.id.sOlas -> "olas"
        R.id.sPajaros -> "pajaros"
        R.id.sRio -> "rio"
        else -> "lluvia"
    }

    private fun minutosElegidos() = if (minutos.checkedRadioButtonId == R.id.min10) 10 else 20

    private fun activar() {
        val falta = faltantes().firstOrNull { it.obligatorio }
        if (falta != null) {
            Toast.makeText(this, "Primero activa: ${falta.texto}", Toast.LENGTH_LONG).show()
            falta.arreglar()
            return
        }
        val disparo = Alarma.proximaHora(hora.hour, hora.minute)
        val antes = minutosElegidos()
        Alarma.prefs(this).edit()
            .putInt(Alarma.K_HORA, hora.hour)
            .putInt(Alarma.K_MINUTO, hora.minute)
            .putInt(Alarma.K_ANTES, antes)
            .putString(Alarma.K_SONIDO, sonidoElegido())
            .putLong(Alarma.K_DISPARO, disparo)
            .putBoolean(Alarma.K_ACTIVA, true)
            .apply()

        if (!Alarma.programar(this, disparo, antes)) {
            Alarma.prefs(this).edit().putBoolean(Alarma.K_ACTIVA, false).apply()
            Toast.makeText(this, "Falta el permiso de alarmas exactas", Toast.LENGTH_LONG).show()
            actualizarEstado()
            return
        }

        val restante = (disparo - System.currentTimeMillis()) / 60_000L
        Toast.makeText(
            this,
            "Sonará en ${restante / 60} h ${restante % 60} min",
            Toast.LENGTH_LONG
        ).show()
        actualizarEstado()
    }

    private fun actualizarEstado() {
        val p = Alarma.prefs(this)
        val formato = DateFormat.getTimeFormat(this)
        val activa = p.getBoolean(Alarma.K_ACTIVA, false) &&
            p.getLong(Alarma.K_DISPARO, 0L) > System.currentTimeMillis()

        val texto = StringBuilder()
        if (activa) {
            val disparo = p.getLong(Alarma.K_DISPARO, 0L)
            val suave = disparo - p.getInt(Alarma.K_ANTES, 20) * 60_000L
            texto.append("⏰ Alarma activa: ${formato.format(Date(disparo))}\n")
            texto.append("Sonido suave desde las ${formato.format(Date(suave))}")
        } else {
            texto.append("Sin alarma activa")
        }

        val audio = getSystemService(AudioManager::class.java)
        val vol = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        if (vol * 10 < max * 3) {
            texto.append("\n\n⚠ El volumen de alarma de tu celular está bajo. Súbelo en Ajustes > Sonido.")
        }
        estado.text = texto

        val falta = faltantes().firstOrNull()
        if (falta == null) {
            permisos.visibility = View.GONE
        } else {
            permisos.visibility = View.VISIBLE
            permisos.text = if (falta.obligatorio) {
                "Falta un permiso: ${falta.texto}. Toca aquí para activarlo."
            } else {
                "Recomendado: ${falta.texto}. Toca aquí."
            }
        }
    }

    private fun abrirAjuste(accion: String) {
        try {
            startActivity(Intent(accion, Uri.parse("package:$packageName")))
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
    }

    private fun faltantes(): List<Falta> {
        val lista = mutableListOf<Falta>()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            lista += Falta("notificaciones", true) {
                if (shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
                    requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                } else {
                    startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    )
                }
            }
        }
        if (!Alarma.puedeProgramarExacta(this) && Build.VERSION.SDK_INT >= 31) {
            lista += Falta("alarmas exactas", true) {
                abrirAjuste(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
            }
        }
        if (Build.VERSION.SDK_INT >= 34 &&
            !getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        ) {
            lista += Falta("mostrar alarma en pantalla completa", true) {
                abrirAjuste(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
            }
        }
        if (!getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)) {
            lista += Falta("quitar el ahorro de batería para esta app (más segura en algunos celulares)", false) {
                abrirAjuste(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            }
        }
        return lista
    }

    private fun empezarPrueba() {
        val res = when (sonidoElegido()) {
            "olas" -> R.raw.olas
            "pajaros" -> R.raw.pajaros
            "rio" -> R.raw.rio
            else -> R.raw.lluvia
        }
        prueba = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            resources.openRawResourceFd(res).use { afd ->
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            }
            isLooping = true
            setVolume(0.5f, 0.5f)
            prepare()
            start()
        }
        probar.text = "■ Detener"
    }

    private fun pararPrueba() {
        prueba?.let {
            try { it.stop() } catch (_: Exception) {}
            it.release()
        }
        prueba = null
        probar.text = "▶ Escuchar"
    }
}
