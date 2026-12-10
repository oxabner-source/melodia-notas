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
    private lateinit var panelNotas: LinearLayout
    private lateinit var detalle: TextView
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
        panelNotas.removeAllViews()
        detalle.text = ""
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

    private fun transcribirPistas() {
        val pistas = Separador.NOMBRES.map { it to File(filesDir, "pista_$it.wav") }
        if (pistas.any { !it.second.exists() }) {
            estado.text = "Primero toca 'Separar instrumentos'"
            return
        }
        panelNotas.removeAllViews()
        detalle.text = ""
        estado.text = "Transcribiendo..."
        Thread {
            try {
                val t0 = System.currentTimeMillis()
                val res = Transcriptor.transcribirPistas(this, pistas) { nombre ->
                    runOnUiThread { estado.text = "Transcribiendo: $nombre" }
                }
                val seg = (System.currentTimeMillis() - t0) / 1000f
                val sb = StringBuilder("Transcripción lista en %.1f s\n\nNotas por pista:\n".format(seg))
                for ((nombre, notas) in res) sb.append("$nombre: ${notas.size}\n")
                sb.append("\nToca una pista para ver sus notas")
                runOnUiThread {
                    estado.text = sb.toString()
                    for ((nombre, notas) in res) {
                        val b = Button(this).apply {
                            text = "♪ $nombre (${notas.size})"
                            setOnClickListener { mostrarNotas(nombre, notas) }
                        }
                        panelNotas.addView(b)
                    }
                }
            } catch (e: Throwable) {
                runOnUiThread { estado.text = "Error: ${e.message}" }
            }
        }.start()
    }

    private fun mostrarNotas(nombre: String, notas: List<Nota>) {
        val sb = StringBuilder("$nombre: ${notas.size} notas\n\n")
        for (n in notas.take(200)) {
            sb.append(
                "%s   %.2f s   (%.2f s)\n".format(
                    NoteDetector.nombre(n.midi), n.inicio, n.duracion
                )
            )
        }
        detalle.text = sb.toString()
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
        val botonTranscribir = Button(this).apply {
            text = "Transcribir pistas guardadas"
            setOnClickListener { transcribirPistas() }
        }
        val botonParar = Button(this).apply {
            text = "⏹ Parar audio"
            setOnClickListener { detenerAudio() }
        }
        estado = TextView(this).apply {
            text = "Elige una opción"
            setPadding(0, 48, 0, 24)
        }
        panelPistas = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        panelNotas = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        detalle = TextView(this).apply { setPadding(0, 24, 0, 24) }
        val contenido = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(estado)
            addView(panelNotas)
            addView(detalle)
            addView(panelPistas)
        }
        val scroll = ScrollView(this).apply { addView(contenido) }

        capa.addView(botonNotas)
        capa.addView(botonSeparar)
        capa.addView(botonTranscribir)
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
