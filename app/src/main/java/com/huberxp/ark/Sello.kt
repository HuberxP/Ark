package com.huberxp.ark

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/** Cada estilo usa una letra vistosa para la hora y el lugar, y otra fácil de leer para el detalle. */
enum class Estilo(val nombre: String, val titulo: Int, val texto: Int) {
    LETRERO("Letrero", R.font.bungee, R.font.barlow_condensed),
    ESTAMPA("Estampa", R.font.black_ops_one, R.font.barlow_condensed),
    MARCADOR("Marcador", R.font.permanent_marker, R.font.barlow_condensed),
    FUTURO("Futuro", R.font.audiowide, R.font.chakra_petch_semibold),
    RETRO("Retro", R.font.righteous, R.font.outfit_semibold),
}

/** Contenido de la marca de agua: la hora y el detalle van abajo; los lugares, arriba. */
data class Marca(
    val hora: String?,
    val periodo: String?,
    val fecha: String?,
    val detalles: List<String>,
    val lugares: List<Pair<String, String>>,
    val escala: Float,
    val estilo: Estilo,
    val color: Int,
)

/** La misma marca se usa en la vista previa, en la foto y en cada cuadro del video. */
object Sello {
    private val dias = listOf("LUN", "MAR", "MIÉ", "JUE", "VIE", "SÁB", "DOM")
    private val meses = listOf("ENE", "FEB", "MAR", "ABR", "MAY", "JUN", "JUL", "AGO", "SEP", "OCT", "NOV", "DIC")
    private val tinta = Color.rgb(18, 20, 22)

    @Volatile
    private var letras: Map<Int, Typeface> = emptyMap()

    /** Carga las letras; se llama una vez al abrir la app. */
    fun preparar(contexto: Context) {
        letras = Estilo.entries.flatMap { listOf(it.titulo, it.texto) }.distinct()
            .mapNotNull { id -> ResourcesCompat.getFont(contexto, id)?.let { id to it } }.toMap()
    }

    fun modeloCelular(): String {
        val marca = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        return if (Build.MODEL.startsWith(marca, ignoreCase = true)) Build.MODEL else "$marca ${Build.MODEL}"
    }

    fun marca(a: Ajustes, lugar: Lugar?, ahora: LocalDateTime = LocalDateTime.now()): Marca {
        val h = if (a.formato24) ahora.hour else (ahora.hour + 11) % 12 + 1
        val detalles = buildList {
            if (a.usaUbicacion) {
                if (lugar == null) {
                    add("Ubicación no disponible")
                } else {
                    if (a.direccion && lugar.direccion != null) add(lugar.direccion)
                    if (a.coordenadas || lugar.direccion == null) {
                        add(String.format(Locale.US, "%.6f, %.6f (±%.0f m)", lugar.lat, lugar.lon, lugar.precision))
                    }
                }
            }
            val quien = listOfNotNull(
                a.nombrePersona.trim().takeIf { a.persona && it.isNotEmpty() },
                modeloCelular().takeIf { a.modelo },
            )
            if (quien.isNotEmpty()) add(quien.joinToString(" · "))
        }
        return Marca(
            hora = if (a.hora) String.format(Locale.US, "%02d:%02d:%02d", h, ahora.minute, ahora.second) else null,
            periodo = if (a.hora && !a.formato24) (if (ahora.hour < 12) "AM" else "PM") else null,
            fecha = if (!a.fecha) null else
                "${dias[ahora.dayOfWeek.value - 1]} ${ahora.dayOfMonth} ${meses[ahora.monthValue - 1]} ${ahora.year}",
            detalles = detalles,
            lugares = a.campos.filter { it.valor.isNotBlank() }.map { it.nombre to it.valor },
            escala = a.escala,
            estilo = a.estilo,
            color = a.color,
        )
    }

    /**
     * Dibuja la marca en un lienzo de [ancho] x [alto] cuyo contenido debe girarse
     * [giro] grados en sentido horario para que el texto quede al derecho.
     */
    fun dibujarGirado(c: Canvas, ancho: Float, alto: Float, giro: Int, espejo: Boolean, m: Marca) {
        val acostado = giro % 180 != 0
        val w = if (acostado) alto else ancho
        val h = if (acostado) ancho else alto
        c.save()
        c.translate(ancho / 2, alto / 2)
        c.rotate(giro.toFloat())
        if (espejo) c.scale(-1f, 1f)
        c.translate(-w / 2, -h / 2)
        dibujar(c, w, h, m)
        c.restore()
    }

    fun dibujar(c: Canvas, w: Float, h: Float, m: Marca, lado: Float = min(w, h)) {
        val unidad = lado * 0.034f * m.escala
        val margen = lado * 0.025f
        bloque(c, w, h, margen, unidad, m)
        var y = margen
        m.lugares.forEach { (nombre, valor) -> y += etiqueta(c, w, y, margen, unidad, nombre, valor, m) + unidad * 0.35f }
    }

    private fun pincel(letra: Int, tamano: Float, tono: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = letras[letra] ?: Typeface.DEFAULT_BOLD
        textSize = tamano
        color = tono
    }

    private fun alto(p: Paint): Float = Rect().also { p.getTextBounds("0", 0, 1, it) }.height().toFloat()

    /** Cada cifra ocupa el mismo ancho para que el reloj no se mueva al avanzar. */
    private fun hora(c: Canvas?, texto: String, x: Float, y: Float, p: Paint): Float {
        val celda = ('0'..'9').maxOf { p.measureText(it.toString()) }
        var dx = 0f
        texto.forEach { ch ->
            val s = ch.toString()
            val propio = p.measureText(s)
            val paso = if (ch.isDigit()) celda else propio
            c?.drawText(s, x + dx + (paso - propio) / 2, y, p)
            dx += paso
        }
        return dx
    }

    private fun parrafo(texto: String, p: TextPaint, maximo: Float, derecha: Boolean): StaticLayout {
        val natural = texto.split("\n").maxOf { ceil(p.measureText(it)).toInt() + 1 }
        return StaticLayout.Builder.obtain(texto, 0, texto.length, p, min(natural, maximo.toInt().coerceAtLeast(1)))
            .setAlignment(if (derecha) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false).build()
    }

    private fun StaticLayout.anchoReal() = (0 until lineCount).maxOf { getLineWidth(it) }

    private fun bloque(c: Canvas, w: Float, h: Float, margen: Float, unidad: Float, m: Marca) {
        if (m.hora == null && m.fecha == null && m.detalles.isEmpty()) return
        val interior = w * 0.86f - unidad * 1.8f

        fun anchoTitulo(u: Float): Float {
            val deHora = m.hora?.let {
                val periodo = m.periodo?.let { t -> u * 0.4f + pincel(m.estilo.titulo, u * 1.1f, 0).measureText(t) } ?: 0f
                hora(null, it, 0f, 0f, pincel(m.estilo.titulo, u * 2.4f, 0)) + periodo
            } ?: 0f
            val deFecha = m.fecha?.let { pincel(m.estilo.titulo, u * 1.1f, 0).measureText(it) } ?: 0f
            return max(deHora, deFecha)
        }

        // Si la hora no cabe con el tamaño elegido, se encoge todo el bloque.
        val u = unidad * min(1f, interior / anchoTitulo(unidad).coerceAtLeast(1f))
        val pHora = pincel(m.estilo.titulo, u * 2.4f, Color.WHITE)
        val pFecha = pincel(m.estilo.titulo, u * 1.1f, m.color)
        val pTexto = pincel(m.estilo.texto, u * 1.05f, Color.WHITE)
        val detalle = if (m.detalles.isEmpty()) null else parrafo(m.detalles.joinToString("\n"), pTexto, interior, false)

        val separa = u * 0.5f
        val partes = listOfNotNull(
            m.hora?.let { alto(pHora) }, m.fecha?.let { alto(pFecha) }, detalle?.height?.toFloat()
        )
        val relleno = u * 0.7f
        val barra = u * 0.3f
        val ancho = max(anchoTitulo(u), detalle?.anchoReal() ?: 0f) + barra + relleno * 2
        val altura = partes.sum() + separa * (partes.size - 1) + relleno * 2
        val x = margen
        var y = h - margen - altura

        c.drawRoundRect(x, y, x + ancho, y + altura, u * 0.35f, u * 0.35f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(160, 10, 13, 16)
        })
        c.drawRoundRect(x, y, x + barra, y + altura, barra / 2, barra / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = m.color
        })
        val tx = x + barra + relleno
        y += relleno
        m.hora?.let {
            y += alto(pHora)
            val fin = hora(c, it, tx, y, pHora)
            m.periodo?.let { t -> c.drawText(t, tx + fin + u * 0.4f, y, pFecha) }
            y += separa
        }
        m.fecha?.let {
            y += alto(pFecha)
            c.drawText(it, tx, y, pFecha)
            y += separa
        }
        detalle?.let {
            c.save()
            c.translate(tx, y)
            it.draw(c)
            c.restore()
        }
    }

    /** Devuelve la altura de la etiqueta dibujada. */
    private fun etiqueta(
        c: Canvas, w: Float, y: Float, margen: Float, u: Float, nombre: String, valor: String, m: Marca,
    ): Float {
        val maximo = w * 0.5f
        val titulo = parrafo(nombre.uppercase(), pincel(m.estilo.texto, u * 0.85f, tinta), maximo, true)
        val dato = parrafo(valor, pincel(m.estilo.titulo, u * 1.7f, tinta), maximo, true)
        val relleno = u * 0.55f
        val ancho = max(titulo.anchoReal(), dato.anchoReal()) + relleno * 2
        val altura = titulo.height + dato.height + relleno * 1.4f
        val derecha = w - margen
        c.drawRoundRect(derecha - ancho, y, derecha, y + altura, u * 0.35f, u * 0.35f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = m.color
        })
        c.save()
        c.translate(derecha - relleno - titulo.width, y + relleno * 0.7f)
        titulo.draw(c)
        c.translate((titulo.width - dato.width).toFloat(), titulo.height.toFloat())
        dato.draw(c)
        c.restore()
        return altura
    }
}
