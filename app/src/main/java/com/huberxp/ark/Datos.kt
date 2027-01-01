package com.huberxp.ark

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Dato que va arriba a la derecha (Lugar, Área, Pasillo...). [valor] queda fijo hasta que el usuario lo quite. */
data class Campo(
    val nombre: String,
    val valor: String = "",
    val opciones: List<String> = emptyList(),
    val id: String = UUID.randomUUID().toString(),
)

enum class Flash { NO, AUTO, MAXIMO }

data class Ajustes(
    val hora: Boolean = true,
    val formato24: Boolean = false,
    val fecha: Boolean = true,
    val direccion: Boolean = true,
    val coordenadas: Boolean = true,
    val persona: Boolean = true,
    val nombrePersona: String = "",
    val modelo: Boolean = false,
    val escala: Float = 1f,
    val estilo: Estilo = Estilo.LETRERO,
    val fondo: Fondo = Fondo.CLASICO,
    val centrado: Boolean = true,
    val color: Int = COLORES.first().second,
    val flash: Flash = Flash.NO,
    val sugerencias: Boolean = true,
    val limpiarEscaneo: Boolean = true,
    val pdf: Boolean = true,
    val hd: Boolean = false,
    val marcaEscaneo: Boolean = false,
    val campos: List<Campo> = listOf(Campo("Lugar")),
) {
    val usaUbicacion get() = direccion || coordenadas
}

/** Todos son claros para que se lean sobre fondo oscuro y con letra negra encima. */
val COLORES = listOf(
    "ámbar" to 0xFFFFC21A, "lima" to 0xFFB8F23A, "cian" to 0xFF3DD9F5, "naranja" to 0xFFFF8A3D, "blanco" to 0xFFFFFFFF,
    "rojo" to 0xFFFF5C5C, "rosado" to 0xFFFF7AC6, "verde" to 0xFF2EE59D, "azul" to 0xFF5C9DFF, "violeta" to 0xFFB794FF,
).map { (nombre, color) -> nombre to color.toInt() }

data class Lugar(val lat: Double, val lon: Double, val precision: Float, val direccion: String?)

class Almacen(contexto: Context) {
    private val prefs = contexto.getSharedPreferences("ajustes", Context.MODE_PRIVATE)

    fun guardar(a: Ajustes) {
        val campos = JSONArray()
        a.campos.forEach { c ->
            campos.put(
                JSONObject().put("id", c.id).put("nombre", c.nombre).put("valor", c.valor)
                    .put("opciones", JSONArray(c.opciones))
            )
        }
        val json = JSONObject().put("version", 2)
            .put("estilo", a.estilo.name).put("color", a.color).put("fondo", a.fondo.name).put("centrado", a.centrado).put("flash", a.flash.name)
            .put("sugerencias", a.sugerencias).put("limpiarEscaneo", a.limpiarEscaneo).put("pdf", a.pdf).put("hd", a.hd).put("marcaEscaneo", a.marcaEscaneo)
            .put("hora", a.hora).put("formato24", a.formato24).put("fecha", a.fecha)
            .put("direccion", a.direccion).put("coordenadas", a.coordenadas)
            .put("persona", a.persona).put("nombrePersona", a.nombrePersona)
            .put("modelo", a.modelo).put("escala", a.escala.toDouble())
            .put("campos", campos)
        prefs.edit().putString("json", json.toString()).apply()
    }

    fun leer(): Ajustes {
        val base = Ajustes()
        val texto = prefs.getString("json", null) ?: return base
        return try {
            val j = JSONObject(texto)
            val campos = j.getJSONArray("campos")
            val version = j.optInt("version", 1)
            Ajustes(
                hora = j.optBoolean("hora", base.hora),
                formato24 = j.optBoolean("formato24", base.formato24),
                fecha = j.optBoolean("fecha", base.fecha),
                direccion = j.optBoolean("direccion", base.direccion),
                coordenadas = j.optBoolean("coordenadas", base.coordenadas),
                persona = j.optBoolean("persona", base.persona),
                nombrePersona = j.optString("nombrePersona"),
                modelo = j.optBoolean("modelo", base.modelo),
                escala = j.optDouble("escala", 1.0).toFloat(),
                estilo = Estilo.entries.find { it.name == j.optString("estilo") } ?: base.estilo,
                fondo = Fondo.entries.find { it.name == j.optString("fondo") } ?: base.fondo,
                centrado = j.optBoolean("centrado", base.centrado),
                color = j.optInt("color", base.color),
                flash = Flash.entries.find { it.name == j.optString("flash") } ?: base.flash,
                sugerencias = j.optBoolean("sugerencias", base.sugerencias),
                limpiarEscaneo = j.optBoolean("limpiarEscaneo", base.limpiarEscaneo),
                pdf = j.optBoolean("pdf", base.pdf),
                hd = j.optBoolean("hd", base.hd),
                marcaEscaneo = j.optBoolean("marcaEscaneo", base.marcaEscaneo),
                campos = List(campos.length()) { i ->
                    val c = campos.getJSONObject(i)
                    val o = c.getJSONArray("opciones")
                    Campo(
                        // Desde la versión 2 el campo inicial se llama Lugar.
                        nombre = c.getString("nombre").let { if (version < 2 && it == "Módulo") "Lugar" else it },
                        valor = c.getString("valor"),
                        opciones = List(o.length()) { o.getString(it) },
                        id = c.getString("id"),
                    )
                },
            )
        } catch (e: org.json.JSONException) {
            base
        }
    }
}
