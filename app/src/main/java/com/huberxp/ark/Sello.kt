package com.huberxp.ark

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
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

/**
 * Cada estilo usa una letra vistosa para la hora y el lugar, y otra fácil de leer para el detalle.
 * [ajuste] empareja el tamaño de las letras que son más anchas o más angostas que las demás.
 */
enum class Estilo(val nombre: String, val titulo: Int, val texto: Int, val ajuste: Float = 1f) {
    LETRERO("Letrero", R.font.bungee, R.font.barlow_condensed),
    ESTAMPA("Estampa", R.font.black_ops_one, R.font.barlow_condensed),
    MARCADOR("Marcador", R.font.permanent_marker, R.font.barlow_condensed),
    FUTURO("Futuro", R.font.audiowide, R.font.chakra_petch_semibold),
    RETRO("Retro", R.font.righteous, R.font.outfit_semibold),
    TITULAR("Titular", R.font.anton, R.font.barlow_condensed, 1.1f),
    COMIC("Cómic", R.font.bangers, R.font.barlow_condensed, 1.2f),
    DIGITAL("Digital", R.font.orbitron, R.font.chakra_petch_semibold),
    PIXEL("Pixel", R.font.press_start, R.font.chakra_petch_semibold, 0.78f),
    CARRERA("Carrera", R.font.racing_sans, R.font.barlow_condensed, 1.1f),
    MAQUINA("Máquina", R.font.special_elite, R.font.special_elite, 1.1f),
    ELEGANTE("Elegante", R.font.lobster, R.font.outfit_semibold, 1.15f),
    UNIVERSIDAD("Universidad", R.font.graduate, R.font.barlow_condensed),
}

enum class Fondo(val nombre: String) {
    CLASICO("Clásico"),
    SEGURIDAD("Seguridad"),
    COLOR("A color"),
    NEGRO("Negro"),
    BLANCO("Blanco"),
    DIFUMINADO("Difuminado"),
    BORDE("Borde"),
    NINGUNO("Sin fondo"),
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
    val fondo: Fondo,
    val centrado: Boolean,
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
            fondo = a.fondo,
            centrado = a.centrado,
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
        bloque(c, w, h, margen, unidad, m, ocupa = 0.86f)
        etiquetas(c, w, margen, unidad, m, ocupa = 0.5f)
    }

    /** Alto de la franja que necesita [dibujarPie] en una hoja de ancho [w]. */
    fun altoPie(w: Float, m: Marca): Float = pie(null, w, 0f, m)

    /** Marca para documentos: ocupa su propia franja de [w] x [h], sin tapar el texto de la hoja. */
    fun dibujarPie(c: Canvas, w: Float, h: Float, m: Marca) {
        pie(c, w, h, m)
    }

    private fun pie(c: Canvas?, w: Float, h: Float, m: Marca): Float {
        val unidad = w * 0.022f * m.escala
        val margen = w * 0.02f
        val izquierda = bloque(c, w, h, margen, unidad, m, ocupa = 0.6f)
        val derecha = etiquetas(c, w, margen, unidad, m, ocupa = 0.3f)
        val alto = max(izquierda, derecha)
        return if (alto == 0f) 0f else alto + margen * 2
    }

    /** Dibuja los lugares uno debajo de otro y devuelve cuánto ocupan. */
    private fun etiquetas(c: Canvas?, w: Float, margen: Float, u: Float, m: Marca, ocupa: Float): Float {
        var y = margen
        m.lugares.forEach { (nombre, valor) -> y += etiqueta(c, w, y, margen, u, nombre, valor, m, ocupa) + u * 0.35f }
        return if (m.lugares.isEmpty()) 0f else y - margen - u * 0.35f
    }

    // ---- Textos ----

    /** Texto medido por su tinta real, sin los espacios propios de cada letra: así queda bien centrado. */
    private class Pieza(val ancho: Float, val alto: Float, val pintar: (Canvas, Float, Float) -> Unit)

    private class Tono(val texto: Int, val realce: Int, val contorno: Boolean = false)

    private fun pincel(letra: Int, tamano: Float, tono: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = letras[letra] ?: Typeface.DEFAULT_BOLD
        textSize = tamano
        color = tono
    }

    private fun medir(p: Paint, texto: String) = Rect().also { p.getTextBounds(texto, 0, texto.length, it) }

    /** Sin fondo, cada letra lleva un borde oscuro para leerse sobre cualquier imagen. */
    private fun trazar(p: Paint, contorno: Boolean, dibujo: () -> Unit) {
        if (contorno) {
            val original = p.color
            p.style = Paint.Style.STROKE
            p.strokeJoin = Paint.Join.ROUND
            p.strokeWidth = p.textSize * 0.16f
            p.color = Color.argb(235, 8, 10, 12)
            dibujo()
            p.style = Paint.Style.FILL
            p.color = original
        }
        dibujo()
    }

    private fun renglon(texto: String, p: TextPaint, contorno: Boolean): Pieza {
        val caja = medir(p, texto)
        return Pieza(caja.width().toFloat(), caja.height().toFloat()) { c, x, y ->
            trazar(p, contorno) { c.drawText(texto, x - caja.left, y - caja.top, p) }
        }
    }

    /** Cada cifra ocupa el mismo ancho para que el reloj no se mueva al avanzar. */
    private fun reloj(hora: String, periodo: String?, p: TextPaint, pPeriodo: TextPaint, contorno: Boolean): Pieza {
        val celda = ('0'..'9').maxOf { p.measureText(it.toString()) }
        val pasos = hora.map { if (it.isDigit()) celda else p.measureText(it.toString()) }
        val cifras = medir(p, "0")
        val aire = pPeriodo.textSize * 0.35f
        val ancho = pasos.sum() + if (periodo == null) 0f else aire + pPeriodo.measureText(periodo)
        return Pieza(ancho, cifras.height().toFloat()) { c, x, y ->
            val base = y - cifras.top
            trazar(p, contorno) {
                var dx = x
                hora.forEachIndexed { i, ch ->
                    val s = ch.toString()
                    c.drawText(s, dx + (pasos[i] - p.measureText(s)) / 2, base, p)
                    dx += pasos[i]
                }
            }
            if (periodo != null) trazar(pPeriodo, contorno) { c.drawText(periodo, x + pasos.sum() + aire, base, pPeriodo) }
        }
    }

    private fun parrafo(texto: String, p: TextPaint, maximo: Float, centrado: Boolean, contorno: Boolean): Pieza {
        val natural = texto.split("\n").maxOf { ceil(p.measureText(it)).toInt() + 1 }
        val capa = StaticLayout.Builder
            .obtain(texto, 0, texto.length, p, min(natural, maximo.toInt().coerceAtLeast(1)))
            .setAlignment(if (centrado) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL)
            .setIncludePad(false).build()
        fun linea(i: Int) = medir(p, texto.substring(capa.getLineStart(i), capa.getLineEnd(i)).trim().ifEmpty { "0" })
        val ultima = capa.lineCount - 1
        val arriba = capa.getLineBaseline(0) + linea(0).top
        val abajo = capa.getLineBaseline(ultima) + linea(ultima).bottom
        val ancho = (0..ultima).maxOf { capa.getLineWidth(it) }
        val sobra = if (centrado) (capa.width - ancho) / 2 else 0f
        return Pieza(ancho, (abajo - arriba).toFloat()) { c, x, y ->
            c.save()
            c.translate(x - sobra, y - arriba)
            trazar(p, contorno) { capa.draw(c) }
            c.restore()
        }
    }

    // ---- Recuadros ----

    /** Devuelve su altura; sin lienzo solo la calcula. [ocupa] es la parte del ancho que puede usar. */
    private fun bloque(c: Canvas?, w: Float, h: Float, margen: Float, unidad: Float, m: Marca, ocupa: Float): Float {
        if (m.hora == null && m.fecha == null && m.detalles.isEmpty()) return 0f
        val tono = when (m.fondo) {
            Fondo.COLOR, Fondo.BLANCO -> Tono(tinta, tinta)
            Fondo.NINGUNO -> Tono(Color.WHITE, m.color, contorno = true)
            else -> Tono(Color.WHITE, m.color)
        }
        fun titulos(u: Float): List<Pieza> {
            val t = u * m.estilo.ajuste
            val chica = pincel(m.estilo.titulo, t * 1.1f, tono.realce)
            return listOfNotNull(
                m.hora?.let { reloj(it, m.periodo, pincel(m.estilo.titulo, t * 2.4f, tono.texto), chica, tono.contorno) },
                m.fecha?.let { renglon(it, chica, tono.contorno) },
            )
        }

        // Si la hora no cabe con el tamaño elegido, se encoge todo el bloque.
        val interior = w * ocupa - unidad * 1.8f
        val u = unidad * min(1f, interior / (titulos(unidad).maxOfOrNull { it.ancho } ?: 1f).coerceAtLeast(1f))
        val piezas = titulos(u) + listOfNotNull(
            m.detalles.takeIf { it.isNotEmpty() }?.let {
                parrafo(it.joinToString("\n"), pincel(m.estilo.texto, u * 1.05f, tono.texto), interior, m.centrado, tono.contorno)
            }
        )

        val relleno = if (m.fondo == Fondo.NINGUNO) u * 0.15f else u * 0.75f
        val separa = u * 0.55f
        val conBarra = m.fondo in listOf(Fondo.CLASICO, Fondo.NEGRO, Fondo.BLANCO) ||
            m.fondo == Fondo.DIFUMINADO && !m.centrado
        val arriba = when {
            m.fondo == Fondo.SEGURIDAD -> u * 0.65f
            conBarra && m.centrado -> u * 0.28f
            else -> 0f
        }
        val izquierda = if (conBarra && !m.centrado) u * 0.3f else 0f
        val anchoTexto = piezas.maxOf { it.ancho }
        val alto = piezas.sumOf { it.alto.toDouble() }.toFloat() + separa * (piezas.size - 1) + relleno * 2 + arriba
        if (c == null) return alto
        val caja = RectF(margen, h - margen - alto, margen + anchoTexto + relleno * 2 + izquierda, h - margen)

        recuadro(c, caja, u, m, esEtiqueta = false)
        recortar(c, caja, u) {
            val barra = Paint().apply { color = if (m.fondo == Fondo.BLANCO && m.color == Color.WHITE) tinta else m.color }
            when {
                m.fondo == Fondo.SEGURIDAD -> franjas(c, RectF(caja.left, caja.top, caja.right, caja.top + arriba), m.color)
                arriba > 0 -> c.drawRect(caja.left, caja.top, caja.right, caja.top + arriba, barra)
                izquierda > 0 -> c.drawRect(caja.left, caja.top, caja.left + izquierda, caja.bottom, barra)
            }
        }
        apilar(c, piezas, caja.left + izquierda + relleno, caja.top + arriba + relleno, anchoTexto, separa, m.centrado)
        return alto
    }

    /** Recuadro del lugar: el nombre y el valor van siempre centrados. Devuelve su altura. */
    private fun etiqueta(
        c: Canvas?, w: Float, y: Float, margen: Float, u: Float, nombre: String, valor: String, m: Marca, ocupa: Float,
    ): Float {
        val tono = when (m.fondo) {
            Fondo.NEGRO, Fondo.BORDE -> Tono(Color.WHITE, m.color)
            Fondo.NINGUNO -> Tono(Color.WHITE, m.color, contorno = true)
            else -> Tono(tinta, tinta)
        }
        val maximo = w * ocupa
        val piezas = listOf(
            parrafo(nombre.uppercase(), pincel(m.estilo.texto, u * 0.9f, tono.texto), maximo, true, tono.contorno),
            parrafo(valor, pincel(m.estilo.titulo, u * 1.7f * m.estilo.ajuste, tono.realce), maximo, true, tono.contorno),
        )
        val relleno = if (m.fondo == Fondo.NINGUNO) u * 0.15f else u * 0.65f
        val separa = u * 0.5f
        val franja = if (m.fondo == Fondo.SEGURIDAD) u * 0.5f else 0f
        val anchoTexto = max(piezas.maxOf { it.ancho }, u * 2.6f)
        val alto = piezas[0].alto + piezas[1].alto + separa + relleno * 2 + franja
        if (c == null) return alto
        val caja = RectF(w - margen - anchoTexto - relleno * 2, y, w - margen, y + alto)
        recuadro(c, caja, u, m, esEtiqueta = true)
        if (franja > 0) {
            recortar(c, caja, u) {
                franjas(c, RectF(caja.left, caja.bottom - franja, caja.right, caja.bottom), Color.WHITE.takeIf { m.color != it } ?: m.color)
            }
        }
        apilar(c, piezas, caja.left + relleno, y + relleno, anchoTexto, separa, centrado = true)
        return alto
    }

    private fun apilar(
        c: Canvas, piezas: List<Pieza>, x: Float, y: Float, ancho: Float, separa: Float, centrado: Boolean,
    ) {
        var dy = y
        piezas.forEach {
            it.pintar(c, if (centrado) x + (ancho - it.ancho) / 2 else x, dy)
            dy += it.alto + separa
        }
    }

    private fun recuadro(c: Canvas, caja: RectF, u: Float, m: Marca, esEtiqueta: Boolean) {
        val radio = u * 0.4f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        when (m.fondo) {
            Fondo.NINGUNO -> return
            Fondo.NEGRO -> p.color = tinta
            Fondo.BLANCO -> p.color = Color.rgb(250, 250, 248)
            Fondo.COLOR -> p.color = m.color
            Fondo.BORDE -> p.color = Color.argb(110, 8, 10, 12)
            Fondo.CLASICO, Fondo.SEGURIDAD, Fondo.DIFUMINADO ->
                p.color = if (esEtiqueta) m.color else Color.argb(if (m.fondo == Fondo.SEGURIDAD) 200 else 160, 10, 13, 16)
        }
        if (m.fondo == Fondo.DIFUMINADO && !esEtiqueta) {
            val oscuro = Color.argb(205, 8, 10, 12)
            val claro = Color.argb(0, 8, 10, 12)
            // Se desvanece hacia los lados si va centrado, o solo hacia la derecha.
            p.shader = if (m.centrado) {
                LinearGradient(caja.left, 0f, caja.right, 0f, intArrayOf(claro, oscuro, oscuro, claro), floatArrayOf(0f, 0.25f, 0.75f, 1f), Shader.TileMode.CLAMP)
            } else {
                LinearGradient(caja.left, 0f, caja.right, 0f, intArrayOf(oscuro, oscuro, claro), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            }
        }
        c.drawRoundRect(caja, radio, radio, p)
        if (m.fondo == Fondo.BORDE) {
            val grosor = u * 0.18f
            val dentro = RectF(caja).apply { inset(grosor / 2, grosor / 2) }
            c.drawRoundRect(dentro, radio, radio, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = grosor
                color = m.color
            })
        }
    }

    private fun recortar(c: Canvas, caja: RectF, u: Float, dibujo: () -> Unit) {
        c.save()
        c.clipPath(Path().apply { addRoundRect(caja, u * 0.4f, u * 0.4f, Path.Direction.CW) })
        dibujo()
        c.restore()
    }

    /** Franjas diagonales de señal de seguridad. */
    private fun franjas(c: Canvas, zona: RectF, color: Int) {
        c.save()
        c.clipRect(zona)
        c.drawRect(zona, Paint().apply { this.color = color })
        val oscuro = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = tinta }
        val paso = zona.height()
        var x = zona.left - paso
        while (x < zona.right + paso) {
            c.drawPath(Path().apply {
                moveTo(x, zona.bottom)
                lineTo(x + paso, zona.top)
                lineTo(x + paso * 2, zona.top)
                lineTo(x + paso, zona.bottom)
                close()
            }, oscuro)
            x += paso * 2
        }
        c.restore()
    }
}
