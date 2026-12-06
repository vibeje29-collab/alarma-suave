package com.victor.alarmasuave

import android.app.Activity
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import java.util.Date

/** Pantalla que aparece sobre la pantalla de bloqueo para apagar la alarma. */
class RingActivity : Activity() {

    companion object {
        var actual: RingActivity? = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_ring)
        actual = this

        val suave = SoundService.modoActual == SoundService.MODO_SUAVE
        findViewById<TextView>(R.id.titulo).text =
            if (suave) "Despertando de a poco…" else "¡Buenos días, Victor!"
        findViewById<TextView>(R.id.hora).text = DateFormat.getTimeFormat(this).format(Date())

        findViewById<Button>(R.id.apagar).apply {
            text = if (suave) "Silenciar sonido suave" else "Apagar"
            setOnClickListener {
                startService(Intent(this@RingActivity, SoundService::class.java).setAction(SoundService.ACCION_APAGAR))
                finish()
            }
        }
    }

    override fun onDestroy() {
        if (actual === this) actual = null
        super.onDestroy()
    }
}
