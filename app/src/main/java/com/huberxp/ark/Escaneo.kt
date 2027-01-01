package com.huberxp.ark

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.sqrt

object Escaneo {
    private const val MAXIMO = 12_000_000.0

    /** Guarda cada hoja como imagen y, si se pide, todas juntas en un PDF. Devuelve la última imagen. */
    fun guardar(contexto: Context, paginas: List<Uri>, limpiar: Boolean, pdf: Boolean): Uri {
        if (paginas.isEmpty()) throw IOException("El escaneo llegó vacío")
        val base = Galeria.nombre("ESCANEO")
        val hojas = mutableListOf<PaginaPdf>()
        var ultima: Uri? = null
        paginas.forEachIndexed { i, origen ->
            val hoja = preparar(contexto, origen, limpiar)
            val nombre = if (paginas.size == 1) "$base.jpg" else "${base}_p${i + 1}.jpg"
            ultima = Galeria.guardar(
                contexto, MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                "${Environment.DIRECTORY_PICTURES}/Ark", nombre, "image/jpeg",
            ) { it.write(hoja.jpeg) }
            if (pdf) hojas += hoja
        }
        if (pdf) {
            Galeria.guardar(
                contexto, MediaStore.Files.getContentUri("external"),
                "${Environment.DIRECTORY_DOCUMENTS}/Ark", "$base.pdf", "application/pdf",
            ) { escribirPdf(it, hojas) }
        }
        return ultima!!
    }

    private fun preparar(contexto: Context, origen: Uri, limpiar: Boolean): PaginaPdf {
        val mapa = ImageDecoder.decodeBitmap(ImageDecoder.createSource(contexto.contentResolver, origen)) { d, info, _ ->
            d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            d.isMutableRequired = true
            val total = info.size.width.toDouble() * info.size.height
            if (total > MAXIMO) {
                val f = sqrt(MAXIMO / total)
                d.setTargetSize((info.size.width * f).toInt(), (info.size.height * f).toInt())
            }
        }
        if (limpiar) {
            val px = IntArray(mapa.width * mapa.height)
            mapa.getPixels(px, 0, mapa.width, 0, 0, mapa.width, mapa.height)
            if (Limpieza.limpiar(px, mapa.width, mapa.height)) {
                mapa.setPixels(px, 0, mapa.width, 0, 0, mapa.width, mapa.height)
            }
        }
        val jpeg = ByteArrayOutputStream().also {
            if (!mapa.compress(Bitmap.CompressFormat.JPEG, 93, it)) throw IOException("Falló la compresión")
        }.toByteArray()
        return PaginaPdf(jpeg, mapa.width, mapa.height).also { mapa.recycle() }
    }
}
