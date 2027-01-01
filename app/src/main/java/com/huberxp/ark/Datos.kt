package com.huberxp.ark

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Dato del lugar (Módulo, Área, Pasillo...). [valor] queda fijo hasta que el usuario lo quite. */
data class Campo(
    val nombre: String,
    val valor: String = "",
    val opciones: List<String> = emptyList(),
    val id: String = UUID.randomUUID().toString(),
)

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
    val campos: List<Campo> = listOf(Campo("Módulo")),
) {
    val usaUbicacion get() = direccion || coordenadas
}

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
        val json = JSONObject()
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
                campos = List(campos.length()) { i ->
                    val c = campos.getJSONObject(i)
                    val o = c.getJSONArray("opciones")
                    Campo(
                        nombre = c.getString("nombre"),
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
