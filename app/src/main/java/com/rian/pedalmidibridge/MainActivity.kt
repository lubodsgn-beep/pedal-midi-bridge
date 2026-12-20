package com.rian.pedalmidibridge

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
        val status = TextView(this).apply {
            text = "Saída MIDI virtual • CC64 • Canal 1"
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 24)
        }
        val down = Button(this).apply {
            text = "TESTAR: PRESSIONAR"
            setOnClickListener {
                PedalMidiDeviceService.active?.sendSustain(true)
                status.text = "CC64 = 127 • pressionado"
            }
        }
        val up = Button(this).apply {
            text = "TESTAR: SOLTAR"
            setOnClickListener {
                PedalMidiDeviceService.active?.sendSustain(false)
                status.text = "CC64 = 0 • solto"
            }
        }
        layout.addView(title); layout.addView(status); layout.addView(down); layout.addView(up)
        setContentView(layout)
    }
}
