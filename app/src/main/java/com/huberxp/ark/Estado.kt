package com.huberxp.ark

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.net.Uri
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale

class Estado(private val app: Application) : AndroidViewModel(app) {
    private val almacen = Almacen(app)

    init {
        Sello.preparar(app)
    }

    var ajustes by mutableStateOf(almacen.leer())
        private set
    var lugar by mutableStateOf<Lugar?>(null)
        private set

    fun marca() = Sello.marca(ajustes, lugar)

    fun cambiar(f: (Ajustes) -> Ajustes) {
        ajustes = f(ajustes)
        almacen.guardar(ajustes)
    }

    fun cambiarCampo(id: String, f: (Campo) -> Campo) = cambiar { a ->
        a.copy(campos = a.campos.map { if (it.id == id) f(it) else it })
    }

    /** Fija el valor y, si las sugerencias están activas, lo recuerda para la próxima vez. */
    fun fijar(id: String, valor: String) = cambiarCampo(id) { c ->
        val v = valor.trim()
        c.copy(valor = v, opciones = if (!ajustes.sugerencias || v.isEmpty() || v in c.opciones) c.opciones else c.opciones + v)
    }

    // ---- Ubicación ----
    private val cliente = LocationServices.getFusedLocationProviderClient(app)
    private var ultimaBuscada: Location? = null
    private var direccion: String? = null
    private var buscando = false

    private val escucha = object : LocationCallback() {
        override fun onLocationResult(r: LocationResult) {
            r.lastLocation?.let(::recibir)
        }
    }

    @SuppressLint("MissingPermission")
    fun iniciarUbicacion() {
        val permitido = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            .any { ContextCompat.checkSelfPermission(app, it) == PackageManager.PERMISSION_GRANTED }
        if (!permitido || !ajustes.usaUbicacion) return
        val pedido = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10_000L)
            .setMinUpdateIntervalMillis(5_000L).build()
        cliente.requestLocationUpdates(pedido, escucha, Looper.getMainLooper())
    }

    fun detenerUbicacion() {
        cliente.removeLocationUpdates(escucha)
    }

    private fun recibir(l: Location) {
        val previa = ultimaBuscada
        // Si se alejó de donde se buscó la dirección, la anterior ya no sirve.
        if (previa != null && previa.distanceTo(l) > 150f) direccion = null
        lugar = Lugar(l.latitude, l.longitude, l.accuracy, direccion)
        if (!ajustes.direccion || buscando) return
        if (direccion != null && previa != null && previa.distanceTo(l) < 40f) return
        buscando = true
        viewModelScope.launch {
            val encontrada = withContext(Dispatchers.IO) { buscarDireccion(l) }
            buscando = false
            if (encontrada != null) {
                direccion = encontrada
                ultimaBuscada = l
                lugar = lugar?.copy(direccion = encontrada)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun buscarDireccion(l: Location): String? = try {
        Geocoder(app, Locale("es", "CO")).getFromLocation(l.latitude, l.longitude, 1)
            ?.firstOrNull()?.getAddressLine(0)
    } catch (e: IOException) {
        null // Sin internet: quedan las coordenadas.
    } catch (e: IllegalArgumentException) {
        null
    }

    // ---- Escáner ----
    var procesandoEscaneo by mutableStateOf(false)
        private set

    fun guardarEscaneo(paginas: List<Uri>, alTerminar: (Uri?, String) -> Unit) {
        val a = ajustes
        val m = if (a.marcaEscaneo) marca() else null
        procesandoEscaneo = true
        viewModelScope.launch {
            val resultado = withContext(Dispatchers.Default) {
                runCatching { Escaneo.guardar(app, paginas, limpiar = a.limpiarEscaneo, pdf = a.pdf, marca = m) }
            }
            procesandoEscaneo = false
            resultado.onSuccess {
                val hojas = if (paginas.size == 1) "Escaneo guardado" else "${paginas.size} páginas guardadas"
                alTerminar(it, if (a.pdf) "$hojas, con PDF en Documentos/Ark" else hojas)
            }.onFailure {
                Log.e("Ark", "Escaneo no guardado", it)
                alTerminar(null, "No se pudo guardar el escaneo")
            }
        }
    }

    override fun onCleared() = detenerUbicacion()
}
