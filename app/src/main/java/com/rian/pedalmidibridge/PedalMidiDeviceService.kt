package com.rian.pedalmidibridge

import android.media.midi.MidiDeviceService
import android.media.midi.MidiReceiver
import android.util.Log

class PedalMidiDeviceService : MidiDeviceService() {
    override fun onGetInputPortReceivers(): Array<MidiReceiver> = emptyArray()

    fun sendSustain(pressed: Boolean, channel: Int = 0) {
        val value = if (pressed) 127 else 0
        val message = byteArrayOf((0xB0 or channel.coerceIn(0, 15)).toByte(), 64, value.toByte())
        try {
            outputPortReceivers.forEach { it.send(message, 0, message.size, System.nanoTime() / 1000L) }
        } catch (e: Exception) {
            Log.e("PedalMidiBridge", "Falha ao enviar CC64", e)
        }
    }

    companion object {
        @Volatile var active: PedalMidiDeviceService? = null
    }

    override fun onCreate() {
        super.onCreate()
        active = this
    }

    override fun onDestroy() {
        active = null
        super.onDestroy()
    }
}
