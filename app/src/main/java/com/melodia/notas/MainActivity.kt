package com.melodia.notas

import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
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
                runOnUiThread { estado.text = "Analizando notas..." }
                val notas = NoteDetector.detectar(a)
                val seg = a.samples.size.toFloat() / a.sampleRate
                val sb = StringBuilder(
                    "Duración: %.1f s\nNotas: %d\n\n".format(seg, notas.size)
                )
                for (n in notas.take(300)) {
                    sb.append(
                        "%s   %.2f s   (%.2f s)\n".format(
                            NoteDetector.nombre(n.midi), n.inicio, n.duracion
                        )
                    )
                }
                sb.toString()
            } catch (e: Throwable) {
                "Error: ${e.message}"
            }
            runOnUiThread { estado.text = texto }
        }.start()
    }

    private fun probarModelo() {
        estado.text = "Cargando modelo (puede tardar)..."
        Thread {
            val texto = try {
                SeparatorModel.probar(this)
            } catch (e: Throwable) {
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
        val botonModelo = Button(this).apply {
            text = "Probar modelo de separación"
            setOnClickListener { probarModelo() }
        }
        estado = TextView(this).apply {
            text = "Elige un archivo"
            setPadding(0, 48, 0, 0)
        }
        val scroll = ScrollView(this).apply { addView(estado) }
        capa.addView(boton)
        capa.addView(botonModelo)
        capa.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )
        setContentView(capa)
    }
}
