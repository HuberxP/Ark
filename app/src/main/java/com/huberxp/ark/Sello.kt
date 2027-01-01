package com.huberxp.ark

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.min

/** Textos de la marca de agua: [izquierda] va abajo, [derecha] va arriba. */
data class Textos(val izquierda: String, val derecha: String, val escala: Float)

/** La misma marca se usa en la vista previa, en la foto y en cada cuadro del video. */
object Sello {
    private val es = Locale("es", "CO")
    private val fecha = DateTimeFormatter.ofPattern("dd/MM/yyyy", es)
    private val hora24 = DateTimeFormatter.ofPattern("HH:mm:ss", es)
    private val hora12 = DateTimeFormatter.ofPattern("hh:mm:ss a", Locale.US)

    @Volatile
    private var letra: Typeface = Typeface.DEFAULT_BOLD

    /** Carga la letra Outfit; se llama una vez al abrir la app. */
    fun preparar(contexto: Context) {
        ResourcesCompat.getFont(contexto, R.font.outfit_semibold)?.let { letra = it }
    }

    fun modeloCelular(): String {
        val marca = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        return if (Build.MODEL.startsWith(marca, ignoreCase = true)) Build.MODEL else "$marca ${Build.MODEL}"
    }

    fun textos(a: Ajustes, lugar: Lugar?, ahora: LocalDateTime = LocalDateTime.now()): Textos {
        val izquierda = buildList {
            val momento = buildList {
                if (a.fecha) add(ahora.format(fecha))
                if (a.hora) add(ahora.format(if (a.formato24) hora24 else hora12))
            }
            if (momento.isNotEmpty()) add(momento.joinToString("  "))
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
            if (a.persona && a.nombrePersona.isNotBlank()) add(a.nombrePersona.trim())
            if (a.modelo) add(modeloCelular())
        }
        val derecha = a.campos.filter { it.valor.isNotBlank() }.map { "${it.nombre}: ${it.valor}" }
        return Textos(izquierda.joinToString("\n"), derecha.joinToString("\n"), a.escala)
    }

    /**
     * Dibuja la marca derecha en un lienzo de [ancho] x [alto] cuyo contenido debe girarse
     * [giro] grados en sentido horario para que el texto quede al derecho.
     */
    fun dibujarGirado(c: Canvas, ancho: Float, alto: Float, giro: Int, espejo: Boolean, t: Textos) {
        val acostado = giro % 180 != 0
        val w = if (acostado) alto else ancho
        val h = if (acostado) ancho else alto
        c.save()
        c.translate(ancho / 2, alto / 2)
        c.rotate(giro.toFloat())
        if (espejo) c.scale(-1f, 1f)
        c.translate(-w / 2, -h / 2)
        dibujar(c, w, h, t)
        c.restore()
    }

    fun dibujar(c: Canvas, w: Float, h: Float, t: Textos) {
        val lado = min(w, h)
        val pintura = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = lado * 0.034f * t.escala
            typeface = letra
            fontFeatureSettings = "'tnum'" // Cifras del mismo ancho: el reloj no se mueve al avanzar.
            setShadowLayer(textSize * 0.12f, 0f, textSize * 0.05f, Color.BLACK)
        }
        val margen = lado * 0.025f
        panel(c, w, h, margen, t.izquierda, pintura, derecha = false)
        panel(c, w, h, margen, t.derecha, pintura, derecha = true)
    }

    private fun panel(
        c: Canvas, w: Float, h: Float, margen: Float,
        texto: String, pintura: TextPaint, derecha: Boolean,
    ) {
        if (texto.isEmpty()) return
        val relleno = pintura.textSize * 0.45f
        val maximo = (w * 0.8f - 2 * relleno).toInt().coerceAtLeast(1)
        val natural = texto.split("\n").maxOf { ceil(pintura.measureText(it)).toInt() + 1 }
        val texLayout = StaticLayout.Builder
            .obtain(texto, 0, texto.length, pintura, min(natural, maximo))
            .setAlignment(if (derecha) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, 1.08f)
            .build()
        // El fondo se ajusta al renglón más largo, aunque el texto haya ocupado varios.
        val anchoTexto = (0 until texLayout.lineCount).maxOf { texLayout.getLineWidth(it) }
        val pw = anchoTexto + 2 * relleno
        val ph = texLayout.height + 2 * relleno
        val x = if (derecha) w - margen - pw else margen
        val y = if (derecha) margen else h - margen - ph
        val fondo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(105, 0, 0, 0) }
        c.drawRoundRect(x, y, x + pw, y + ph, relleno * 0.7f, relleno * 0.7f, fondo)
        c.save()
        val sobra = if (derecha) texLayout.width - anchoTexto else 0f
        c.translate(x + relleno - sobra, y + relleno)
        texLayout.draw(c)
        c.restore()
    }
}
