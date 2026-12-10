package com.melodia.notas

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteOrder

class AudioData(val samples: FloatArray, val sampleRate: Int)

object AudioDecoder {
    fun decode(context: Context, uri: Uri): AudioData {
        val extractor = MediaExtractor()
        extractor.setDataSource(context, uri, null)
        var pista = -1
        var formato: MediaFormat? = null
        for (i in 0 until extractor.trackCount) {
            val f = extractor.getTrackFormat(i)
            if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) {
                pista = i
                formato = f
                break
            }
        }
        require(pista >= 0 && formato != null) { "No hay pista de audio" }
        extractor.selectTrack(pista)

        val mime = formato.getString(MediaFormat.KEY_MIME)!!
        val codec = MediaCodec.createDecoderByType(mime)
        codec.configure(formato, null, null, 0)
        codec.start()

        var sampleRate = formato.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var canales = formato.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        val info = MediaCodec.BufferInfo()
        var entradaFin = false
        var salidaFin = false
        var out = FloatArray(sampleRate * 60)
        var n = 0

        while (!salidaFin) {
            if (!entradaFin) {
                val idx = codec.dequeueInputBuffer(10000)
                if (idx >= 0) {
                    val buf = codec.getInputBuffer(idx)!!
                    val size = extractor.readSampleData(buf, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(idx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        entradaFin = true
                    } else {
                        codec.queueInputBuffer(idx, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val o = codec.dequeueOutputBuffer(info, 10000)
            if (o >= 0) {
                val buf = codec.getOutputBuffer(o)!!
                buf.position(info.offset)
                buf.limit(info.offset + info.size)
                val shorts = buf.order(ByteOrder.nativeOrder()).asShortBuffer()
                val frames = shorts.remaining() / canales
                if (n + frames > out.size) out = out.copyOf(maxOf(out.size * 2, n + frames))
                for (f in 0 until frames) {
                    var s = 0f
                    for (c in 0 until canales) s += shorts.get(f * canales + c) / 32768f
                    out[n++] = s / canales
                }
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) salidaFin = true
            } else if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val nf = codec.outputFormat
                sampleRate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                canales = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            }
        }
        codec.stop()
        codec.release()
        extractor.release()
        return AudioData(out.copyOf(n), sampleRate)
    }
}
