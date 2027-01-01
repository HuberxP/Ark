package com.huberxp.ark

import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Deja un documento con el papel blanco y la letra nítida: calcula la luz del papel por zonas,
 * la descuenta (quita sombras y tonos amarillos), sube el contraste y enfoca.
 */
object Limpieza {
    /** Radio, en zonas, de las manchas oscuras que se consideran contenido y no sombra. */
    private const val HUECO = 5

    /** Cambia [px] (ARGB, [w] x [h]) en el sitio. Devuelve false si parece una foto y no la tocó. */
    fun limpiar(px: IntArray, w: Int, h: Int): Boolean {
        val lado = max(12, min(w, h) / 48)
        val gw = (w + lado - 1) / lado
        val gh = (h + lado - 1) / lado
        val fondo = Array(3) { FloatArray(gw * gh) }

        // Tono del papel en cada zona: promedio de su parte más clara.
        IntStream.range(0, gh).parallel().forEach { gy ->
            val histo = IntArray(256)
            for (gx in 0 until gw) {
                histo.fill(0)
                var n = 0
                recorrer(gx, gy, lado, w, h) { i -> histo[luz(px[i])]++; n++ }
                var corte = 255
                var suma = histo[255]
                while (corte > 0 && suma < n * 0.3f) suma += histo[--corte]
                var r = 0L; var g = 0L; var b = 0L; var k = 0
                recorrer(gx, gy, lado, w, h) { i ->
                    val p = px[i]
                    if (luz(p) >= corte) {
                        r += p shr 16 and 255; g += p shr 8 and 255; b += p and 255; k++
                    }
                }
                val o = gy * gw + gx
                fondo[0][o] = r.toFloat() / k; fondo[1][o] = g.toFloat() / k; fondo[2][o] = b.toFloat() / k
            }
        }

        val brillo = FloatArray(gw * gh) { (fondo[0][it] * 77 + fondo[1][it] * 150 + fondo[2][it] * 29) / 256 }
        val papel = brillo.sortedArray()[(brillo.size * 0.8f).toInt().coerceAtMost(brillo.size - 1)].coerceAtLeast(40f)

        // Un logo o una foto pegada no es papel: se rellena con el tono del papel que lo rodea.
        // Las sombras, que son grandes, se conservan y por eso se descuentan.
        val original = fondo.map { it.copyOf() }
        for (k in 0..2) {
            repeat(HUECO) { fondo[k] = extremo(fondo[k], gw, gh, mayor = true) }
            repeat(HUECO) { fondo[k] = extremo(fondo[k], gw, gh, mayor = false) }
        }
        if (papel < 90f || !pareceDocumento(original, fondo)) return false
        for (k in 0..2) {
            val canal = suavizar(suavizar(fondo[k], gw, gh), gw, gh)
            fondo[k] = FloatArray(canal.size) { max(canal[it], papel * 0.2f) }
        }

        val curva = IntArray(1024) { v ->
            val t = ((v - 45f) / (222f - 45f)).coerceIn(0f, 1f)
            (255 * (t * t * (3 - 2 * t) * 0.45f + t * 0.55f) + 0.5f).toInt()
        }
        IntStream.range(0, h).parallel().forEach { y ->
            val fy = ((y + 0.5f) / lado - 0.5f).coerceIn(0f, gh - 1f)
            val y0 = fy.toInt(); val y1 = min(y0 + 1, gh - 1); val ty = fy - y0
            for (x in 0 until w) {
                val fx = ((x + 0.5f) / lado - 0.5f).coerceIn(0f, gw - 1f)
                val x0 = fx.toInt(); val x1 = min(x0 + 1, gw - 1); val tx = fx - x0
                val i = y * w + x
                val p = px[i]
                fun canal(k: Int, v: Int): Int {
                    val f = fondo[k]
                    val a = f[y0 * gw + x0] * (1 - tx) + f[y0 * gw + x1] * tx
                    val b = f[y1 * gw + x0] * (1 - tx) + f[y1 * gw + x1] * tx
                    return curva[min(1023, (v * 255f / max(1f, a * (1 - ty) + b * ty)).toInt())]
                }
                px[i] = (255 shl 24) or (canal(0, p shr 16 and 255) shl 16) or
                    (canal(1, p shr 8 and 255) shl 8) or canal(2, p and 255)
            }
        }
        enfocar(px, w, h)
        return true
    }

    /** En un documento casi todas las zonas muestran papel y con el mismo tinte; en una foto, no. */
    private fun pareceDocumento(zonas: List<FloatArray>, papel: Array<FloatArray>): Boolean {
        val n = zonas[0].size
        fun suma(c: List<FloatArray>, i: Int) = (c[0][i] + c[1][i] + c[2][i]).coerceAtLeast(1f)
        val conPapel = (0 until n).count { suma(zonas, it) >= 0.85f * suma(papel.asList(), it) }
        val tintes = zonas.map { canal -> FloatArray(n) { canal[it] / suma(zonas, it) } }
        val comun = tintes.map { it.sortedArray()[n / 2] }
        val mismoTinte = (0 until n).count { i -> (0..2).all { k -> abs(tintes[k][i] - comun[k]) < 0.03f } }
        return conPapel >= n * 0.83f && mismoTinte >= n * 0.7f
    }

    private fun enfocar(px: IntArray, w: Int, h: Int) {
        if (w < 3 || h < 3) return
        var arriba = px.copyOfRange(0, w)
        for (y in 1 until h - 1) {
            val fila = px.copyOfRange(y * w, (y + 1) * w)
            for (x in 1 until w - 1) {
                val i = y * w + x
                val p = fila[x]
                val cerca = (luz(arriba[x]) + luz(px[i + w]) + luz(fila[x - 1]) + luz(fila[x + 1])) / 4
                val dif = luz(p) - cerca
                if (dif > 5 || dif < -5) {
                    val d = dif * 7 / 10
                    px[i] = (255 shl 24) or (((p shr 16 and 255) + d).coerceIn(0, 255) shl 16) or
                        (((p shr 8 and 255) + d).coerceIn(0, 255) shl 8) or ((p and 255) + d).coerceIn(0, 255)
                }
            }
            arriba = fila
        }
    }

    private fun luz(p: Int) = ((p shr 16 and 255) * 77 + (p shr 8 and 255) * 150 + (p and 255) * 29) shr 8

    private inline fun recorrer(gx: Int, gy: Int, lado: Int, w: Int, h: Int, f: (Int) -> Unit) {
        for (y in gy * lado until min(h, (gy + 1) * lado)) for (x in gx * lado until min(w, (gx + 1) * lado)) f(y * w + x)
    }

    private inline fun vecinos(w: Int, h: Int, x: Int, y: Int, f: (Int) -> Unit) {
        for (j in max(0, y - 1)..min(h - 1, y + 1)) for (i in max(0, x - 1)..min(w - 1, x + 1)) f(j * w + i)
    }

    private fun extremo(a: FloatArray, w: Int, h: Int, mayor: Boolean) = FloatArray(a.size) { o ->
        var m = a[o]
        vecinos(w, h, o % w, o / w) { m = if (mayor) max(m, a[it]) else min(m, a[it]) }
        m
    }

    private fun suavizar(a: FloatArray, w: Int, h: Int) = FloatArray(a.size) { o ->
        var s = 0f; var n = 0
        vecinos(w, h, o % w, o / w) { s += a[it]; n++ }
        s / n
    }
}
