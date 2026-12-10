package com.melodia.notas

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

object SeparatorModel {
    private const val NOMBRE = "htdemucs_6s.onnx"
    private const val MUESTRAS = 343980

    fun archivoModelo(context: Context): File {
        val destino = File(context.filesDir, NOMBRE)
        if (!destino.exists()) {
            val tmp = File(context.filesDir, "$NOMBRE.tmp")
            context.assets.open(NOMBRE).use { entrada ->
                tmp.outputStream().use { salida -> entrada.copyTo(salida) }
            }
            tmp.renameTo(destino)
        }
        return destino
    }

    fun probar(context: Context): String {
        val t0 = System.currentTimeMillis()
        val archivo = archivoModelo(context)
        val entorno = OrtEnvironment.getEnvironment()
        val opciones = OrtSession.SessionOptions()
        opciones.setIntraOpNumThreads(4)
        val sesion = entorno.createSession(archivo.absolutePath, opciones)
        val cargaSeg = (System.currentTimeMillis() - t0) / 1000f

        val entradas = sesion.inputInfo.keys.joinToString()
        val salidas = sesion.outputInfo.keys.joinToString()
        val nombreEntrada = sesion.inputInfo.keys.first()

        val buffer = ByteBuffer.allocateDirect(4 * 2 * MUESTRAS)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        val tensor = OnnxTensor.createTensor(
            entorno, buffer, longArrayOf(1, 2, MUESTRAS.toLong())
        )
        val t1 = System.currentTimeMillis()
        val resultado = sesion.run(mapOf(nombreEntrada to tensor))
        val trozoSeg = (System.currentTimeMillis() - t1) / 1000f

        resultado.close()
        tensor.close()
        sesion.close()

        return "Modelo cargado en %.1f s\nTamaño: %d MB\nEntradas: %s\nSalidas: %s\n\nUn trozo de 7.8 s se separó en %.1f s"
            .format(cargaSeg, archivo.length() / 1048576, entradas, salidas, trozoSeg)
    }
}
