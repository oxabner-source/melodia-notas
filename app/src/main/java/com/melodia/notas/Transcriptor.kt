package com.melodia.notas

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

object Transcriptor {
    private const val VENTANA = 43844
    private const val SALTO = 36352
    private const val RELLENO = 3840
    private const val FRAMES_UTILES = 142
    private const val MARGEN = 15
    private const val HOP = 256
    private const val SR = 22050
    private const val UMBRAL_ONSET = 0.5f
    private const val UMBRAL_NOTA = 0.3f
    private const val TOLERANCIA = 11
    private const val MIN_FRAMES = 11

    fun leerWav(archivo: File): FloatArray {
        val b = archivo.readBytes()
        val bb = ByteBuffer.wrap(b, 44, b.size - 44).order(ByteOrder.LITTLE_ENDIAN)
        val n = (b.size - 44) / 2
        return FloatArray(n) { bb.short / 32768f }
    }

    fun transcribirPistas(
        context: Context,
        pistas: List<Pair<String, File>>,
        progreso: (String) -> Unit
    ): Map<String, List<Nota>> {
        val entorno = OrtEnvironment.getEnvironment()
        val opciones = OrtSession.SessionOptions()
        opciones.setIntraOpNumThreads(4)
        val bytes = context.assets.open("nmp.onnx").use { it.readBytes() }
        val sesion = entorno.createSession(bytes, opciones)
        val resultado = LinkedHashMap<String, List<Nota>>()
        try {
            for ((nombre, archivo) in pistas) {
                progreso(nombre)
                resultado[nombre] = transcribir(sesion, entorno, leerWav(archivo))
            }
        } finally {
            sesion.close()
        }
        return resultado
    }

    private fun suma(b: java.nio.FloatBuffer, n: Int): Float {
        var s = 0f
        for (i in 0 until n) s += b.get(i)
        return s
    }

    private fun transcribir(
        sesion: OrtSession, entorno: OrtEnvironment, audio: FloatArray
    ): List<Nota> {
        val frames = audio.size / HOP
        if (frames < 20) return emptyList()
        val nota = Array(frames) { FloatArray(88) }
        val onset = Array(frames) { FloatArray(88) }
        val ventanas = (frames + FRAMES_UTILES - 1) / FRAMES_UTILES
        val nombreEntrada = sesion.inputInfo.keys.first()
        val buf = ByteBuffer.allocateDirect(4 * VENTANA)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        var notaPrimero: Boolean? = null

        for (k in 0 until ventanas) {
            val ini = k * SALTO - RELLENO
            var energia = 0f
            buf.position(0)
            for (i in 0 until VENTANA) {
                val idx = ini + i
                val v = if (idx >= 0 && idx < audio.size) audio[idx] else 0f
                energia += v * v
                buf.put(v)
            }
            if (energia < 1e-6f) continue
            buf.position(0)
            val tensor = OnnxTensor.createTensor(
                entorno, buf, longArrayOf(1, VENTANA.toLong(), 1)
            )
            val res = sesion.run(mapOf(nombreEntrada to tensor))
            val tensores = (0 until 3).map { res.get(it) as OnnxTensor }
            val de88 = tensores.filter { it.info.shape.last() == 88L }
            val a = de88[0].floatBuffer
            val b = de88[1].floatBuffer
            if (notaPrimero == null) {
                notaPrimero = suma(a, 172 * 88) >= suma(b, 172 * 88)
            }
            val bufNota = if (notaPrimero) a else b
            val bufOnset = if (notaPrimero) b else a

            for (f in 0 until FRAMES_UTILES) {
                val g = k * FRAMES_UTILES + f
                if (g >= frames) break
                for (p in 0 until 88) {
                    nota[g][p] = bufNota.get((f + MARGEN) * 88 + p)
                    onset[g][p] = bufOnset.get((f + MARGEN) * 88 + p)
                }
            }
            res.close()
            tensor.close()
        }
        return extraer(nota, onset, frames)
    }

    private fun extraer(
        nota: Array<FloatArray>, onset: Array<FloatArray>, frames: Int
    ): List<Nota> {
        val lista = ArrayList<Nota>()
        for (p in 0 until 88) {
            fun pico(t: Int): Boolean {
                val v = onset[t][p]
                if (v <= UMBRAL_ONSET) return false
                if (t > 0 && onset[t - 1][p] > v) return false
                if (t < frames - 1 && onset[t + 1][p] > v) return false
                return true
            }
            var t = 0
            while (t < frames) {
                if (!pico(t)) {
                    t++
                    continue
                }
                var fin = t
                var bajos = 0
                var u = t + 1
                while (u < frames) {
                    if (pico(u)) break
                    if (nota[u][p] > UMBRAL_NOTA) {
                        fin = u
                        bajos = 0
                    } else {
                        bajos++
                        if (bajos > TOLERANCIA) break
                    }
                    u++
                }
                if (fin - t + 1 >= MIN_FRAMES) {
                    lista.add(
                        Nota(
                            p + 21,
                            t * HOP.toFloat() / SR,
                            (fin - t + 1) * HOP.toFloat() / SR
                        )
                    )
                }
                t = maxOf(fin + 1, t + 1)
            }
        }
        lista.sortBy { it.inicio }
        return lista
    }
}
