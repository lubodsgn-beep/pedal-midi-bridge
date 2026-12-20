package com.rian.pedalmidibridge

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.Process
import android.os.SystemClock
import kotlin.math.sqrt

class PedalAudioService : Service() {
    @Volatile private var monitoring = false
    @Volatile private var pedalPressed = false
    @Volatile private var pulseArmed = true
    @Volatile private var lastPulseAt = 0L
    private var recorder: AudioRecord? = null
    private var audioThread: Thread? = null

    private val triggerThreshold = 40
    private val debounceMs = 120L
    private var noiseFloor = 9.0
    private val rmsHistory = ArrayDeque<Int>(3)

    private fun medianRms(value: Int): Int {
        rmsHistory.addLast(value)
        if (rmsHistory.size > 3) rmsHistory.removeFirst()
        if (rmsHistory.size < 3) return value
        return rmsHistory.sorted()[1]
    }

    private fun adaptiveRearmThreshold(): Int {
        return maxOf(20, (noiseFloor * 1.6 + 8.0).toInt())
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopMonitoring()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_START, null -> {
                startInForeground()
                startMonitoring()
            }
        }
        return START_STICKY
    }

    private fun startInForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Pedal MIDI Bridge", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Mantém a captura do pedal MIDI ativa"
                    setShowBadge(false)
                }
            )
        }
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }.setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentTitle("Pedal MIDI Bridge ativo")
            .setContentText("Capturando o pedal e enviando MIDI")
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startMonitoring() {
        if (monitoring) return
        val sampleRate = 16000
        val minBuffer = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuffer <= 0) {
            sendStatus("Não foi possível iniciar a entrada de áudio.", false)
            stopSelf()
            return
        }
        try {
            val audio = AudioRecord(
                MediaRecorder.AudioSource.MIC, sampleRate, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer, 4096)
            )
            if (audio.state != AudioRecord.STATE_INITIALIZED) {
                audio.release()
                sendStatus("Entrada de áudio indisponível.", false)
                stopSelf()
                return
            }
            recorder = audio
            pedalPressed = false
            pulseArmed = true
            lastPulseAt = 0L
            noiseFloor = 9.0
            rmsHistory.clear()
            audio.startRecording()
            monitoring = true
            sendStatus("Captura ativa. Trigger 40 / rearme adaptativo / filtro mediano / debounce 120 ms.", true)

            audioThread = Thread {
                Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
                val buffer = ShortArray(256)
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
                        val rawRms = sqrt(sum / count).toInt()
                        val rms = medianRms(rawRms)
                        val now = SystemClock.elapsedRealtime()
                        var changed: Boolean? = null

                        // Aprende lentamente o ruído de fundo apenas fora de eventos.
                        if (pulseArmed && rms <= triggerThreshold) {
                            noiseFloor = noiseFloor * 0.98 + rms * 0.02
                        }

                        if (rms <= adaptiveRearmThreshold()) {
                            pulseArmed = true
                        } else if (rms > triggerThreshold && pulseArmed && now - lastPulseAt >= debounceMs) {
                            pulseArmed = false
                            lastPulseAt = now
                            pedalPressed = !pedalPressed
                            changed = pedalPressed
                        }
                        val update = Intent(ACTION_UPDATE).setPackage(packageName)
                            .putExtra(EXTRA_RMS, rms).putExtra(EXTRA_PEAK, peak)
                        if (changed != null) {
                            PedalMidiDeviceService.active?.sendSustain(changed)
                            update.putExtra(EXTRA_PRESSED, changed)
                        }
                        sendBroadcast(update)
                    } else if (count < 0) {
                        sendStatus("Erro lendo a entrada de áudio: $count", false)
                        break
                    }
                }
                try { audio.stop() } catch (_: Exception) {}
                audio.release()
                if (recorder === audio) recorder = null
                if (!monitoring) return@Thread
                monitoring = false
                sendStatus("A captura de áudio foi interrompida.", false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }.also { it.start() }
        } catch (e: SecurityException) {
            sendStatus("Permissão de microfone necessária para iniciar o serviço.", false)
            stopSelf()
        } catch (e: Exception) {
            sendStatus("Falha ao abrir entrada: ${e.message}", false)
            stopSelf()
        }
    }

    private fun stopMonitoring() {
        monitoring = false
        try { recorder?.stop() } catch (_: Exception) {}
        sendStatus("Detecção parada.", false)
    }

    private fun sendStatus(message: String, running: Boolean) {
        sendBroadcast(Intent(ACTION_STATUS).setPackage(packageName)
            .putExtra(EXTRA_MESSAGE, message).putExtra(EXTRA_RUNNING, running))
    }

    override fun onDestroy() {
        stopMonitoring()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.rian.pedalmidibridge.START"
        const val ACTION_STOP = "com.rian.pedalmidibridge.STOP"
        const val ACTION_UPDATE = "com.rian.pedalmidibridge.UPDATE"
        const val ACTION_STATUS = "com.rian.pedalmidibridge.STATUS"
        const val EXTRA_RMS = "rms"
        const val EXTRA_PEAK = "peak"
        const val EXTRA_PRESSED = "pressed"
        const val EXTRA_MESSAGE = "message"
        const val EXTRA_RUNNING = "running"
        private const val CHANNEL_ID = "pedal_capture"
        private const val NOTIFICATION_ID = 1001
    }
}