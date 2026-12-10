package com.melodia.notas

import kotlin.math.*

class Nota(val midi: Int, val inicio: Float, val duracion: Float)

object NoteDetector {
    private val nombres = arrayOf(
        "Do", "Do#", "Re", "Re#", "Mi", "Fa",
        "Fa#", "Sol", "Sol#", "La", "La#", "Si"
    )

    fun nombre(midi: Int) = nombres[midi % 12] + (midi / 12 - 1)

    fun detectar(a: AudioData): List<Nota> {
        val factor = max(1, a.sampleRate / 11025)
        val sr = a.sampleRate / factor
        val m = a.samples.size / factor
        val x = FloatArray(m)
        for (i in 0 until m) {
            var s = 0f
            for (k in 0 until factor) s += a.samples[i * factor + k]
            x[i] = s / factor
        }

        val w = 512
        val hop = 256
        val maxTau = sr / 70
        val minTau = sr / 1200
        val d = FloatArray(maxTau + 1)
        val midis = ArrayList<Int>()

        var pos = 0
        while (pos + w + maxTau < m) {
            var e = 0f
            for (j in 0 until w) e += x[pos + j] * x[pos + j]
            var midi = -1
            if (sqrt(e / w) > 0.02f) {
                for (tau in 1..maxTau) {
                    var sum = 0f
                    for (j in 0 until w) {
                        val df = x[pos + j] - x[pos + j + tau]
                        sum += df * df
                    }
                    d[tau] = sum
                }
                var run = 0f
                d[0] = 1f
                for (tau in 1..maxTau) {
                    run += d[tau]
                    d[tau] = if (run == 0f) 1f else d[tau] * tau / run
                }
                var t = minTau
                while (t < maxTau) {
                    if (d[t] < 0.15f) {
                        while (t + 1 < maxTau && d[t + 1] < d[t]) t++
                        val f = sr.toFloat() / t
                        val v = (69 + 12 * ln(f / 440f) / ln(2f)).roundToInt()
                        if (v in 40..96) midi = v
                        break
                    }
                    t++
                }
            }
            midis.add(midi)
            pos += hop
        }

        val suav = IntArray(midis.size)
        for (i in midis.indices) {
            val ventana = ArrayList<Int>()
            for (k in -2..2) {
                val idx = i + k
                if (idx in midis.indices) ventana.add(midis[idx])
            }
            ventana.sort()
            suav[i] = ventana[ventana.size / 2]
        }

        val dt = hop.toFloat() / sr
        val notas = ArrayList<Nota>()
        var i = 0
        while (i < suav.size) {
            val v = suav[i]
            var j = i
            while (j < suav.size && suav[j] == v) j++
            if (v >= 0 && (j - i) * dt >= 0.08f) {
                notas.add(Nota(v, i * dt, (j - i) * dt))
            }
            i = j
        }
        return notas
    }
}
