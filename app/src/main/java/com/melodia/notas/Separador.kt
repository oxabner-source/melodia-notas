package com.melodia.notas

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class Pistas(val nombres: List<String>, val datos: Array<FloatArray>, val sr: Int)

object Separador {
    private const val SEG = 343980
    private const val SOLAPE = 85994
    val NOMBRES = listOf("bateria", "bajo", "otros", "voz", "guitarra", "piano")

    private fun remuestrear(x: FloatArray, de: Int, a: Int): FloatArray {
        if (de == a) return x
        val n = (x.size.toLong() * a / de).toInt()
        val y = FloatArray(n)
        val razon = de.toDouble() / a
        for (i in 0 until n) {
            val p = i * razon
            val i0 = p.toInt()
            val fr = (p - i0).toFloat()
            val a0 = x[minOf(i0, x.size - 1)]
            val a1 = x[minOf(i0 + 1, x.size - 1)]
            y[i] = a0 + (a1 - a0) * fr
        }
        return y
    }

    fun separar(context: Context, audio: AudioData, progreso: (Int, Int) -> Unit): Pistas {
        val izq = remuestrear(audio.izq, audio.sampleRate, 44100)
        val der = remuestrear(audio.der, audio.sampleRate, 44100)
        val n = izq.size
        val paso = SEG - SOLAPE
        val trozos = maxOf(1, Math.ceil((n - SOLAPE).toDouble() / paso).toInt())
        val total = (trozos - 1) * paso + SEG
        val largo = total / 2
        val acum = Array(6) { FloatArray(largo) }
        val peso = FloatArray(largo)
        val ventana = FloatArray(SEG) { minOf(it + 1, SEG - it).toFloat() }

        val entorno = OrtEnvironment.getEnvironment()
        val opciones = OrtSession.SessionOptions()
        opciones.setIntraOpNumThreads(4)
        val sesion = entorno.createSession(
            SeparatorModel.archivoModelo(context).absolutePath, opciones
        )
        val entrada = ByteBuffer.allocateDirect(4 * 2 * SEG)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()

        try {
            for (k in 0 until trozos) {
                progreso(k, trozos)
                val inicio = k * paso
                entrada.position(0)
                for (i in 0 until SEG) entrada.put(if (inicio + i < n) izq[inicio + i] else 0f)
                for (i in 0 until SEG) entrada.put(if (inicio + i < n) der[inicio + i] else 0f)
                entrada.position(0)

                val tensor = OnnxTensor.createTensor(
                    entorno, entrada, longArrayOf(1, 2, SEG.toLong())
                )
                val resultado = sesion.run(mapOf("mix" to tensor))
                val salida = (resultado.get(0) as OnnxTensor).floatBuffer

                for (s in 0 until 6) {
                    val baseL = (s * 2) * SEG
                    val baseR = (s * 2 + 1) * SEG
                    val destino = acum[s]
                    var i = 0
                    while (i + 1 < SEG) {
                        val m = (salida.get(baseL + i) + salida.get(baseR + i) +
                                salida.get(baseL + i + 1) + salida.get(baseR + i + 1)) / 4f
                        destino[(inicio + i) / 2] += m * ventana[i]
                        i += 2
                    }
                }
                var j = 0
                while (j + 1 < SEG) {
                    peso[(inicio + j) / 2] += ventana[j]
                    j += 2
                }
                resultado.close()
                tensor.close()
            }
        } finally {
            sesion.close()
        }
        progreso(trozos, trozos)

        for (s in 0 until 6) {
            for (p in 0 until largo) {
                if (peso[p] > 0f) acum[s][p] /= peso[p]
            }
        }
        return Pistas(NOMBRES, Array(6) { acum[it].copyOf(n / 2) }, 22050)
    }

    fun guardarWav(archivo: File, datos: FloatArray, sr: Int) {
        val b = ByteBuffer.allocate(44 + datos.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray())
        b.putInt(36 + datos.size * 2)
        b.put("WAVE".toByteArray())
        b.put("fmt ".toByteArray())
        b.putInt(16)
        b.putShort(1)
        b.putShort(1)
        b.putInt(sr)
        b.putInt(sr * 2)
        b.putShort(2)
        b.putShort(16)
        b.put("data".toByteArray())
        b.putInt(datos.size * 2)
        for (x in datos) b.putShort((x.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
        archivo.writeBytes(b.array())
    }
}
