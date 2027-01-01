package com.huberxp.ark

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

object Galeria {
    fun nombre(tipo: String): String =
        "${tipo}_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS"))

    /** Crea un archivo visible para otras apps solo cuando [escribir] termina bien. */
    fun guardar(
        contexto: Context, coleccion: Uri, carpeta: String, nombre: String, tipo: String,
        escribir: (OutputStream) -> Unit,
    ): Uri {
        val galeria = contexto.contentResolver
        val datos = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, nombre)
            put(MediaStore.MediaColumns.MIME_TYPE, tipo)
            put(MediaStore.MediaColumns.RELATIVE_PATH, carpeta)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = galeria.insert(coleccion, datos) ?: throw IOException("El celular no aceptó el archivo")
        var listo = false
        try {
            val salida = galeria.openOutputStream(uri) ?: throw IOException("Sin acceso al archivo")
            salida.use(escribir)
            galeria.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            listo = true
        } finally {
            if (!listo) galeria.delete(uri, null, null)
        }
        return uri
    }
}
