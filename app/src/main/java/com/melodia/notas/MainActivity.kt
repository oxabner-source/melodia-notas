package com.melodia.notas

import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import java.io.File

class MainActivity : ComponentActivity() {
    private lateinit var estado: TextView
    private lateinit var panelPistas: LinearLayout
    private var reproductor: MediaPlayer? = null

    private val selectorNotas = registerForActivityResult(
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

    private val selectorSeparar = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) {
            estado.text = "No se eligió archivo"
            return@registerForActivityResult
        }
        panelPistas.removeAllViews()
        detenerAudio()
        estado.text = "Decodificando..."
        Thread {
            val texto = try {
                val a = AudioDecoder.decode(this, uri)
                val t0 = System.currentTimeMillis()
                val pistas = Separador.separar(this, a) { k, total ->
                    val seg = (System.currentTimeMillis() - t0) / 1000
                    runOnUiThread {
                        estado.text = "Separando instrumentos: trozo ${minOf(k + 1, total)} de $total\nTiempo: $seg s"
                    }
                }
                val seg = (System.currentTimeMillis() - t0) / 1000
                val sb = StringBuilder("Separación lista en $seg s\n\nNivel de cada pista:\n")
                for (p in pistas.datos.indices) {
                    val archivo = File(filesDir, "pista_${pistas.nombres[p]}.wav")
                    Separador.guardarWav(archivo, pistas.datos[p], pistas.sr)
                    var suma = 0.0
                    for (x in pistas.datos[p]) suma += x * x
                    val rms = Math.sqrt(suma / pistas.datos[p].size)
                    sb.append("%s: %.3f\n".format(pistas.nombres[p], rms))
                    runOnUiThread { agregarBoton(pistas.nombres[p], archivo) }
                }
                sb.toString()
            } catch (e: Throwable) {
                "Error: ${e.message}"
            }
            runOnUiThread { estado.text = texto }
        }.start()
    }

    private fun agregarBoton(nombre: String, archivo: File) {
        val b = Button(this).apply {
            text = "▶ $nombre"
            setOnClickListener { reproducir(archivo) }
        }
        panelPistas.addView(b)
    }

    private fun reproducir(archivo: File) {
        detenerAudio()
        reproductor = MediaPlayer().apply {
            setDataSource(archivo.absolutePath)
            prepare()
            start()
        }
    }

    private fun detenerAudio() {
        reproductor?.release()
        reproductor = null
    }

    override fun onDestroy() {
        detenerAudio()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val capa = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
        }
        val botonNotas = Button(this).apply {
            text = "Detectar notas (un instrumento)"
            setOnClickListener { selectorNotas.launch(arrayOf("audio/*", "video/mp4")) }
        }
        val botonSeparar = Button(this).apply {
            text = "Separar instrumentos"
            setOnClickListener { selectorSeparar.launch(arrayOf("audio/*", "video/mp4")) }
        }
        val botonParar = Button(this).apply {
            text = "⏹ Parar audio"
            setOnClickListener { detenerAudio() }
        }
        estado = TextView(this).apply {
            text = "Elige una opción"
            setPadding(0, 48, 0, 24)
        }
        panelPistas = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val contenido = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(estado)
            addView(panelPistas)
        }
        val scroll = ScrollView(this).apply { addView(contenido) }

        capa.addView(botonNotas)
        capa.addView(botonSeparar)
        capa.addView(botonParar)
        capa.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )
        setContentView(capa)
    }
}
