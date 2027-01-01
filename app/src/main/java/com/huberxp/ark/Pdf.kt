package com.huberxp.ark

import java.io.OutputStream
import java.util.Locale

class PaginaPdf(val jpeg: ByteArray, val ancho: Int, val alto: Int)

/** PDF con una imagen JPEG por hoja, sin volver a comprimirla. */
fun escribirPdf(salida: OutputStream, paginas: List<PaginaPdf>) {
    var pos = 0L
    val indices = LongArray(3 + paginas.size * 3)
    fun poner(b: ByteArray) { salida.write(b); pos += b.size }
    fun poner(s: String) = poner(s.toByteArray(Charsets.ISO_8859_1))
    fun objeto(n: Int, cuerpo: () -> Unit) {
        indices[n] = pos
        poner("$n 0 obj\n"); cuerpo(); poner("\nendobj\n")
    }

    poner("%PDF-1.4\n%\u00E2\u00E3\u00CF\u00D3\n")
    objeto(1) { poner("<< /Type /Catalog /Pages 2 0 R >>") }
    objeto(2) {
        val hijos = paginas.indices.joinToString(" ") { "${3 + it * 3} 0 R" }
        poner("<< /Type /Pages /Count ${paginas.size} /Kids [$hijos] >>")
    }
    paginas.forEachIndexed { i, p ->
        val n = 3 + i * 3
        // Ancho de hoja A4; el alto sigue la proporción del documento.
        val w = if (p.ancho <= p.alto) 595f else 842f
        val medida = String.format(Locale.US, "%.2f %.2f", w, w * p.alto / p.ancho)
        val dibujo = String.format(Locale.US, "q %.2f 0 0 %.2f 0 0 cm /Im0 Do Q", w, w * p.alto / p.ancho)
        objeto(n) {
            poner("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $medida] /Contents ${n + 1} 0 R " +
                "/Resources << /XObject << /Im0 ${n + 2} 0 R >> >> >>")
        }
        objeto(n + 1) { poner("<< /Length ${dibujo.length} >>\nstream\n$dibujo\nendstream") }
        objeto(n + 2) {
            poner("<< /Type /XObject /Subtype /Image /Width ${p.ancho} /Height ${p.alto} /ColorSpace /DeviceRGB " +
                "/BitsPerComponent 8 /Filter /DCTDecode /Length ${p.jpeg.size} >>\nstream\n")
            poner(p.jpeg)
            poner("\nendstream")
        }
    }
    val inicio = pos
    poner("xref\n0 ${indices.size}\n0000000000 65535 f \n")
    for (n in 1 until indices.size) poner(String.format(Locale.US, "%010d 00000 n \n", indices[n]))
    poner("trailer\n<< /Size ${indices.size} /Root 1 0 R >>\nstartxref\n$inicio\n%%EOF\n")
}
