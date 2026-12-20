package com.rian.pedalmidibridge

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var level: TextView
    private lateinit var pedalState: TextView
    private lateinit var startButton: Button

    private val updates = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                PedalAudioService.ACTION_UPDATE -> {
                    val rms = intent.getIntExtra(PedalAudioService.EXTRA_RMS, 0)
                    val peak = intent.getIntExtra(PedalAudioService.EXTRA_PEAK, 0)
                    level.text = "RMS: $rms   Pico: $peak"
                    if (intent.hasExtra(PedalAudioService.EXTRA_PRESSED)) {
                        val pressed = intent.getBooleanExtra(PedalAudioService.EXTRA_PRESSED, false)
                        pedalState.text = if (pressed) "Pedal: PRESSIONADO" else "Pedal: SOLTO"
                        status.text = if (pressed) "CC64 = 127 enviado" else "CC64 = 0 enviado"
                    }
                }
                PedalAudioService.ACTION_STATUS -> {
                    status.text = intent.getStringExtra(PedalAudioService.EXTRA_MESSAGE) ?: "Monitoramento ativo"
                    val running = intent.getBooleanExtra(PedalAudioService.EXTRA_RUNNING, false)
                    startButton.isEnabled = !running
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter().apply {
            addAction(PedalAudioService.ACTION_UPDATE)
            addAction(PedalAudioService.ACTION_STATUS)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(updates, filter, Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") registerReceiver(updates, filter)
    }

    override fun onStop() {
        try { unregisterReceiver(updates) } catch (_: Exception) {}
        super.onStop()
    }

    private fun buildScreen() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 28, 28, 28)
        }
        val title = TextView(this).apply {
            text = "Pedal MIDI Bridge"
            textSize = 26f
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            text = "Pronto para iniciar"
            textSize = 17f
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 12)
        }
        pedalState = TextView(this).apply {
            text = "Pedal: SOLTO"
            textSize = 22f
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 12)
        }
        level = TextView(this).apply {
            text = "Nível de sinal: —"
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 20)
        }
        startButton = Button(this).apply {
            text = "INICIAR DETECÇÃO DO PEDAL"
            setOnClickListener { requestAndStart() }
        }
        val stopButton = Button(this).apply {
            text = "PARAR DETECÇÃO"
            setOnClickListener {
                startServiceCommand(PedalAudioService.ACTION_STOP)
                status.text = "Solicitando parada..."
                startButton.isEnabled = true
            }
        }
        val midiDown = Button(this).apply {
            text = "TESTAR MIDI: PRESSIONAR"
            setOnClickListener {
                PedalMidiDeviceService.active?.sendSustain(true)
                status.text = "Teste MIDI enviado: CC64 = 127"
            }
        }
        val midiUp = Button(this).apply {
            text = "TESTAR MIDI: SOLTAR"
            setOnClickListener {
                PedalMidiDeviceService.active?.sendSustain(false)
                status.text = "Teste MIDI enviado: CC64 = 0"
            }
        }
        layout.addView(title)
        layout.addView(status)
        layout.addView(pedalState)
        layout.addView(level)
        layout.addView(startButton)
        layout.addView(stopButton)
        layout.addView(midiDown)
        layout.addView(midiUp)
        setContentView(layout)
    }

    private fun requestAndStart() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 41)
        } else {
            startServiceCommand(PedalAudioService.ACTION_START)
        }
    }

    private fun startServiceCommand(action: String) {
        val intent = Intent(this, PedalAudioService::class.java).setAction(action)
        if (action == PedalAudioService.ACTION_START && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 41 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startServiceCommand(PedalAudioService.ACTION_START)
        } else if (requestCode == 41) {
            status.text = "Permissão do microfone negada."
        }
    }
}