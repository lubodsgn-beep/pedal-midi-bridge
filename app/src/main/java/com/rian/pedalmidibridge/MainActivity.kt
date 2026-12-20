package com.rian.pedalmidibridge

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Process
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.ActivityCompat
import kotlin.math.sqrt

class MainActivity : Activity() {
    private var recorder: AudioRecord? = null
    @Volatile private var monitoring = false
    private lateinit var status: TextView
    private lateinit var level: TextView
    private lateinit var startButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildScreen()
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
            text = "Diagnóstico da entrada P2"
            textSize = 17f
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 12)
        }
        level = TextView(this).apply {
            text = "Nível de sinal: —"
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(0, 12, 0, 20)
        }
        startButton = Button(this).apply {
            text = "INICIAR TESTE DE ENTRADA"
            setOnClickListener { requestAndStart() }
        }
        val stopButton = Button(this).apply {
            text = "PARAR TESTE"
            setOnClickListener { stopMonitoring() }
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
        layout.addView(level)
        layout.addView(startButton)
        layout.addView(stopButton)
        layout.addView(midiDown)
        layout.addView(midiUp)
        setContentView(layout)
    }

    private fun requestAndStart() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 41)
        } else {
            startMonitoring()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 41 && grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startMonitoring()
        } else if (requestCode == 41) {
            status.text = "Permissão do microfone negada."
        }
    }

    private fun startMonitoring() {
        if (monitoring) return
        val sampleRate = 16000
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) {
            status.text = "Não foi possível iniciar a entrada de áudio."
            return
        }
        try {
            val audio = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer, 4096)
            )
            if (audio.state != AudioRecord.STATE_INITIALIZED) {
                audio.release()
                status.text = "Entrada de áudio indisponível."
                return
            }
            recorder = audio
            audio.startRecording()
            monitoring = true
            startButton.isEnabled = false
            status.text = "Ouvindo entrada de áudio. Pressione e solte o pedal."
            Thread {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
                val buffer = ShortArray(1024)
                while (monitoring) {
                    val count = audio.read(buffer, 0, buffer.size)
                    if (count > 0) {
                        var sum = 0.0
                        var peak = 0
                        for (i in 0 until count) {
                            val v = buffer[i].toInt()
                            sum += v.toDouble() * v.toDouble()
                            peak = maxOf(peak, kotlin.math.abs(v))
                        }
                        val rms = sqrt(sum / count).toInt()
                        runOnUiThread {
                            level.text = "Sinal RMS: $rms   Pico: $peak"
                        }
                    } else if (count < 0) {
                        runOnUiThread { status.text = "Erro lendo a entrada: $count" }
                        break
                    }
                }
                try { audio.stop() } catch (_: Exception) {}
                audio.release()
                runOnUiThread {
                    if (recorder === audio) recorder = null
                    startButton.isEnabled = true
                    if (!isFinishing) level.text = "Nível de sinal: —"
                }
            }.start()
        } catch (e: SecurityException) {
            status.text = "Permissão de microfone necessária."
        } catch (e: Exception) {
            status.text = "Falha ao abrir entrada: ${e.message}"
        }
    }

    private fun stopMonitoring() {
        monitoring = false
        status.text = "Teste de entrada parado."
        startButton.isEnabled = true
    }

    override fun onDestroy() {
        stopMonitoring()
        super.onDestroy()
    }
}
