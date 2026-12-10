package com.melodia.notas

import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

class MainActivity : ComponentActivity() {
    private lateinit var estado: TextView

        private val selector = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) {
            estado.text = "No se eligió archivo"
            return@registerForActivityResult
        }
        estado.text = "Decodificando..."
        Thread {
            val texto = try {
                val a = AudioDecoder.decode(this, uri)
                val seg = a.samples.size.toFloat() / a.sampleRate
                "Audio listo\nDuración: %.1f s\nFrecuencia: %d Hz\nMuestras: %d"
                    .format(seg, a.sampleRate, a.samples.size)
            } catch (e: Exception) {
                "Error: ${e.message}"
            }
            runOnUiThread { estado.text = texto }
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val capa = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }
        val boton = Button(this).apply {
            text = "Cargar mp3 / mp4"
            setOnClickListener { selector.launch(arrayOf("audio/*", "video/mp4")) }
        }
        estado = TextView(this).apply {
            text = "Elige un archivo"
            setPadding(0, 48, 0, 0)
        }
        capa.addView(boton)
        capa.addView(estado)
        setContentView(capa)
    }
}
