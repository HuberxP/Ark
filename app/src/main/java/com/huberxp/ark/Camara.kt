package com.huberxp.ark

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageFormat
import android.graphics.Paint
import android.graphics.PorterDuff
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import android.view.Surface
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraEffect
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalZeroShutterLag
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.effects.OverlayEffect
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.MediaStoreOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

private const val ETIQUETA = "Ark"
private const val MAXIMO_EN_COLA = 12

// Viven con la app y no con la pantalla: si se cierra, las fotos pendientes se terminan de guardar.
private val recepcion = Executors.newSingleThreadExecutor()
private val trabajo = Executors.newSingleThreadExecutor()

/** Punto que el usuario tocó para enfocar. Si es [fijo], el enfoque no cambia hasta que lo suelte. */
data class Enfoque(val x: Float, val y: Float, val fijo: Boolean, val estado: Estado) {
    enum class Estado { BUSCANDO, LISTO, FALLO }
}

class Camara(
    private val contexto: Context,
    private val dueno: LifecycleOwner,
    private val vista: PreviewView,
    private val marca: () -> Marca,
    private val alGuardar: (Uri) -> Unit,
    private val alFallar: (String) -> Unit,
) {
    var lista by mutableStateOf(false)
        private set
    /** Fotos que la cámara aún no entrega; mientras tanto no se puede cambiar de modo. */
    var enVuelo by mutableIntStateOf(0)
        private set

    /** Cuenta las fotos en el instante real de la toma, para el parpadeo de la pantalla. */
    var disparos by mutableIntStateOf(0)
        private set

    /** Se oprimió el botón con la imagen desenfocada: la foto sale apenas enfoque. */
    var esperandoEnfoque by mutableStateOf(false)
        private set
    var enfoque by mutableStateOf<Enfoque?>(null)
        private set

    /** Fotos ya tomadas a las que les falta la marca o guardarse. */
    var guardando by mutableIntStateOf(0)
        private set
    var grabando by mutableStateOf(false)
        private set
    var segundos by mutableStateOf(0L)
        private set
    var tieneLuz by mutableStateOf(false)
        private set

    private val principal = ContextCompat.getMainExecutor(contexto)
    private val hiloSello = HandlerThread("sello").apply { start() }
    private var camara: androidx.camera.core.Camera? = null
    private var foto: ImageCapture? = null
    private var video: VideoCapture<Recorder>? = null
    private var efecto: OverlayEffect? = null
    private var grabacion: Recording? = null
    private var cerrada = false
    private var hd = false
    private val alcance = MainScope()

    /** Hasta cuándo manda el punto que tocó el usuario, en vez del centro. */
    private var toqueHasta = 0L

    @Volatile
    private var estadoAf = CaptureResult.CONTROL_AF_STATE_INACTIVE

    // Al salir de la app la cámara se cierra y pierde el enfoque fijado.
    private val alSalir = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) enfoque = null }
        .also { dueno.lifecycle.addObserver(it) }

    var flash: Flash = Flash.NO
        set(valor) {
            field = valor
            aplicarFlash()
        }

    @Volatile
    private var oscuro = false

    /** Orientación en la que se sostiene el celular (la pantalla siempre está vertical). */
    var rotacion: Int = Surface.ROTATION_0
        set(valor) {
            field = valor
            if (!grabando) {
                foto?.targetRotation = valor
                video?.targetRotation = valor
            }
        }

    fun conectar(modoVideo: Boolean, frontal: Boolean, hd: Boolean) {
        this.hd = hd
        lista = false
        val futuro = ProcessCameraProvider.getInstance(contexto)
        futuro.addListener({
            if (cerrada) return@addListener
            try {
                enlazar(futuro.get(), modoVideo, frontal)
                lista = true
            } catch (e: Exception) {
                Log.e(ETIQUETA, "No se pudo abrir la cámara", e)
                alFallar("No se pudo abrir la cámara")
            }
        }, principal)
    }

    @OptIn(ExperimentalZeroShutterLag::class)
    private fun enlazar(proveedor: ProcessCameraProvider, modoVideo: Boolean, frontal: Boolean) {
        proveedor.unbindAll()
        efecto?.close()
        efecto = null
        foto = null
        video = null
        enfoque = null
        toqueHasta = 0L
        estadoAf = CaptureResult.CONTROL_AF_STATE_INACTIVE

        val proporcion =
            if (modoVideo) AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
            else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
        val constructor = Preview.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(proporcion).build())
        vigilarImagen(constructor)
        val previa = constructor.build()
        previa.setSurfaceProvider(vista.surfaceProvider)

        val grupo = UseCaseGroup.Builder().addUseCase(previa)
        if (modoVideo) {
            val grabador = Recorder.Builder()
                .setAspectRatio(AspectRatio.RATIO_16_9)
                .setQualitySelector(
                    QualitySelector.from(Quality.FHD, FallbackStrategy.lowerQualityOrHigherThan(Quality.FHD))
                ).build()
            val v = VideoCapture.withOutput(grabador)
            v.targetRotation = rotacion
            val e = crearEfecto()
            grupo.addUseCase(v).addEffect(e)
            video = v
            efecto = e
        } else {
            // Hasta 12 MP: buen detalle sin agotar la memoria al dibujar la marca.
            val tamano = ResolutionStrategy(
                Size(4000, 3000), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER
            )
            val f = ImageCapture.Builder()
                // HD: enfoca y ajusta la luz antes de cada toma. Normal: usa el cuadro del instante del toque.
                .setCaptureMode(
                    if (hd) ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY else ImageCapture.CAPTURE_MODE_ZERO_SHUTTER_LAG
                )
                .setJpegQuality(if (hd) 100 else 95)
                .setTargetRotation(rotacion)
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setAspectRatioStrategy(proporcion)
                        .setResolutionStrategy(tamano).build()
                ).build()
            grupo.addUseCase(f)
            foto = f
        }
        val lente = if (frontal) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val c = proveedor.bindToLifecycle(dueno, lente, grupo.build())
        camara = c
        tieneLuz = c.cameraInfo.hasFlashUnit()
        if (tieneLuz && c.cameraInfo.isTorchStrengthSupported) {
            c.cameraControl.setTorchStrengthLevel(c.cameraInfo.maxTorchStrengthLevel)
        }
        aplicarFlash()
    }

    /** Sigue el enfoque, y mide si la escena está oscura para el flash automático de los videos. */
    @OptIn(ExperimentalCamera2Interop::class)
    private fun vigilarImagen(constructor: Preview.Builder) {
        Camera2Interop.Extender(constructor).setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(s: CameraCaptureSession, p: CaptureRequest, r: TotalCaptureResult) {
                val iso = r.get(CaptureResult.SENSOR_SENSITIVITY) ?: 0
                val segundos = (r.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 0L) / 1e9
                val pideFlash = r.get(CaptureResult.CONTROL_AE_STATE) == CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED
                oscuro = pideFlash || iso * segundos > 30
                val af = r.get(CaptureResult.CONTROL_AF_STATE) ?: CaptureResult.CONTROL_AF_STATE_INACTIVE
                if (af != estadoAf) Log.d(ETIQUETA, "Estado del enfoque: $estadoAf -> $af")
                estadoAf = af
            }
        })
    }

    /** En fotos dispara el flash a toda potencia; en video usa la linterna al máximo nivel. */
    private fun aplicarFlash() {
        foto?.flashMode = when (flash) {
            Flash.NO -> ImageCapture.FLASH_MODE_OFF
            Flash.AUTO -> ImageCapture.FLASH_MODE_AUTO
            Flash.MAXIMO -> ImageCapture.FLASH_MODE_ON
        }
        if (!tieneLuz) return
        val prender = video != null && (flash == Flash.MAXIMO || flash == Flash.AUTO && grabando && oscuro)
        camara?.cameraControl?.enableTorch(prender)
    }

    /** Graba la marca en los cuadros del video; se redibuja solo cuando el texto cambia. */
    private fun crearEfecto(): OverlayEffect {
        val e = OverlayEffect(CameraEffect.VIDEO_CAPTURE, 0, Handler(hiloSello.looper)) {
            Log.e(ETIQUETA, "Error al poner la marca en el video", it)
        }
        var anterior: Any? = null
        e.setOnDrawListener { cuadro ->
            val m = marca()
            val zona = cuadro.cropRect
            val clave = listOf(m, cuadro.size, zona.toShortString(), cuadro.rotationDegrees, cuadro.isMirroring)
            if (clave != anterior) {
                anterior = clave
                val lienzo = cuadro.overlayCanvas
                lienzo.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                lienzo.save()
                lienzo.translate(zona.left.toFloat(), zona.top.toFloat())
                // El video se mostrará girado rotationDegrees; la marca se dibuja con el giro contrario.
                Sello.dibujarGirado(
                    lienzo, zona.width().toFloat(), zona.height().toFloat(),
                    -cuadro.rotationDegrees, cuadro.isMirroring, m
                )
                lienzo.restore()
            }
            true
        }
        return e
    }

    fun acercar(factor: Float) {
        val c = camara ?: return
        val z = c.cameraInfo.zoomState.value ?: return
        c.cameraControl.setZoomRatio((z.zoomRatio * factor).coerceIn(z.minZoomRatio, z.maxZoomRatio))
    }

    // ---- Enfoque ----
    private fun puedeEnfocar(c: androidx.camera.core.Camera): Boolean {
        val centro = vista.meteringPointFactory.createPoint(vista.width / 2f, vista.height / 2f)
        return c.cameraInfo.isFocusMeteringSupported(
            FocusMeteringAction.Builder(centro, FocusMeteringAction.FLAG_AF).build()
        )
    }

    private fun nitida() = estadoAf == CaptureResult.CONTROL_AF_STATE_PASSIVE_FOCUSED ||
        estadoAf == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED

    /** Enfoca el punto tocado. Con [fijo] el enfoque queda quieto hasta [soltarEnfoque]. */
    fun enfocar(x: Float, y: Float, fijo: Boolean) {
        val c = camara ?: return
        if (!puedeEnfocar(c)) {
            if (fijo) alFallar("Esta cámara no permite cambiar el enfoque")
            return
        }
        val accion = FocusMeteringAction.Builder(
            vista.meteringPointFactory.createPoint(x, y),
            FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE,
        ).apply { if (fijo) disableAutoCancel() else setAutoCancelDuration(6, TimeUnit.SECONDS) }.build()
        val propio = Enfoque(x, y, fijo, Enfoque.Estado.BUSCANDO)
        enfoque = propio
        toqueHasta = SystemClock.elapsedRealtime() + 6_000L
        fun marcar(logrado: Boolean) {
            if (enfoque !== propio) return // Lo reemplazó otro toque o se cerró la cámara.
            Log.i(ETIQUETA, "Enfoque ${if (fijo) "fijo" else "por toque"}: $logrado")
            enfoque = propio.copy(estado = if (logrado) Enfoque.Estado.LISTO else Enfoque.Estado.FALLO)
        }
        c.cameraControl.startFocusAndMetering(accion)
        alcance.launch {
            delay(250) // Da tiempo a que empiece a buscar y no lee el estado anterior.
            val logrado = withTimeoutOrNull(4_000L) {
                while (!terminoDeBuscar()) delay(40)
                nitida()
            }
            marcar(logrado == true)
        }
    }

    private fun terminoDeBuscar() = estadoAf == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED ||
        estadoAf == CaptureResult.CONTROL_AF_STATE_NOT_FOCUSED_LOCKED

    fun soltarEnfoque() {
        enfoque = null
        camara?.cameraControl?.cancelFocusAndMetering()
    }

    /** Quita solo la señal de la pantalla. */
    fun ocultarEnfoque() {
        enfoque = null
    }

    private suspend fun esperarNitidez(maximoMs: Long): Boolean {
        val limite = SystemClock.elapsedRealtime() + maximoMs
        while (SystemClock.elapsedRealtime() < limite) {
            if (nitida()) return true
            delay(25)
        }
        return nitida()
    }

    // ---- Foto ----
    /** Si la imagen ya está nítida dispara al instante; si no, enfoca primero (máximo 1,3 s). */
    fun tomarFoto() {
        val f = foto ?: return
        val c = camara ?: return
        if (esperandoEnfoque || guardando >= MAXIMO_EN_COLA) return
        // En HD la cámara enfoca por su cuenta, y un enfoque fijado por el usuario se respeta.
        if (hd || nitida() || enfoque?.fijo == true || !puedeEnfocar(c)) {
            disparar(f)
            return
        }
        esperandoEnfoque = true
        enVuelo++
        alcance.launch {
            val inicio = SystemClock.elapsedRealtime()
            try {
                if (!esperarNitidez(350)) {
                    if (inicio > toqueHasta) {
                        val centro = vista.meteringPointFactory.createPoint(vista.width / 2f, vista.height / 2f)
                        c.cameraControl.startFocusAndMetering(
                            FocusMeteringAction.Builder(centro, FocusMeteringAction.FLAG_AF)
                                .setAutoCancelDuration(2, TimeUnit.SECONDS).build()
                        )
                    }
                    esperarNitidez(900)
                }
                delay(80) // Deja pasar los cuadros tomados antes de enfocar.
            } finally {
                esperandoEnfoque = false
                enVuelo--
            }
            Log.i(ETIQUETA, "Esperó el enfoque ${SystemClock.elapsedRealtime() - inicio} ms, nítida: ${nitida()}")
            if (foto === f) disparar(f)
        }
    }

    private fun disparar(f: ImageCapture) {
        val m = marca() // La hora es la del momento de la toma.
        disparos++
        val inicio = SystemClock.elapsedRealtime()
        enVuelo++
        guardando++
        f.takePicture(recepcion, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                // Aquí solo se copian los datos: el botón queda libre y la marca se dibuja aparte.
                val cruda = try {
                    Result.success(Cruda.de(image))
                } catch (e: RuntimeException) {
                    Result.failure(e)
                } finally {
                    image.close()
                }
                Log.i(ETIQUETA, "Foto capturada en ${SystemClock.elapsedRealtime() - inicio} ms")
                principal.execute { enVuelo-- }
                trabajo.execute {
                    val resultado = cruda.mapCatching { guardarFoto(it, m) }
                    Log.i(ETIQUETA, "Foto guardada en ${SystemClock.elapsedRealtime() - inicio} ms")
                    principal.execute {
                        guardando--
                        resultado.onSuccess(alGuardar).onFailure {
                            Log.e(ETIQUETA, "Foto no guardada", it)
                            alFallar("No se pudo guardar la foto")
                        }
                    }
                }
            }

            override fun onError(exception: ImageCaptureException) {
                Log.e(ETIQUETA, "Foto no tomada", exception)
                principal.execute {
                    enVuelo--
                    guardando--
                    alFallar("No se pudo tomar la foto")
                }
            }
        })
    }

    private fun guardarFoto(cruda: Cruda, m: Marca): Uri {
        val original = cruda.mapa()
        val acostada = cruda.giro % 180 != 0
        val w = if (acostada) original.height else original.width
        val h = if (acostada) original.width else original.height
        val sellada = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val lienzo = Canvas(sellada)
        lienzo.save()
        lienzo.translate(w / 2f, h / 2f)
        lienzo.rotate(cruda.giro.toFloat())
        lienzo.drawBitmap(original, -original.width / 2f, -original.height / 2f, Paint(Paint.FILTER_BITMAP_FLAG))
        lienzo.restore()
        original.recycle()
        Sello.dibujar(lienzo, w.toFloat(), h.toFloat(), m)
        try {
            return Galeria.guardar(
                contexto, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "${Environment.DIRECTORY_PICTURES}/Ark",
                "${Galeria.nombre("FOTO")}.jpg", "image/jpeg",
            ) { if (!sellada.compress(Bitmap.CompressFormat.JPEG, if (hd) 98 else 94, it)) throw IOException("Falló la compresión") }
        } finally {
            sellada.recycle()
        }
    }

    /** Foto recién tomada, todavía sin marca. Ocupa poco mientras espera su turno. */
    private class Cruda(val giro: Int, private val jpeg: ByteArray?, private val imagen: Bitmap?) {
        fun mapa(): Bitmap = imagen
            ?: BitmapFactory.decodeByteArray(jpeg, 0, jpeg!!.size)
            ?: throw IOException("La cámara entregó una imagen dañada")

        companion object {
            fun de(i: ImageProxy): Cruda {
                val giro = i.imageInfo.rotationDegrees
                if (i.format != ImageFormat.JPEG) return Cruda(giro, null, i.toBitmap())
                val datos = i.planes[0].buffer
                datos.rewind()
                return Cruda(giro, ByteArray(datos.remaining()).also { datos.get(it) }, null)
            }
        }
    }

    // ---- Video ----
    @SuppressLint("MissingPermission")
    fun alternarVideo() {
        grabacion?.let {
            it.stop()
            grabacion = null
            return
        }
        val v = video ?: return
        if (grabando) return // Todavía está cerrando el archivo anterior.
        val datos = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, Galeria.nombre("VIDEO"))
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Ark")
        }
        val salida = MediaStoreOutputOptions
            .Builder(contexto.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
            .setContentValues(datos).build()
        v.targetRotation = rotacion
        var pendiente = v.output.prepareRecording(contexto, salida)
        val conAudio = ContextCompat.checkSelfPermission(contexto, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (conAudio) pendiente = pendiente.withAudioEnabled()
        segundos = 0
        grabando = true
        aplicarFlash()
        grabacion = pendiente.start(principal) { evento ->
            when (evento) {
                is VideoRecordEvent.Status -> segundos = evento.recordingStats.recordedDurationNanos / 1_000_000_000L
                is VideoRecordEvent.Finalize -> terminarVideo(evento)
                else -> Unit
            }
        }
    }

    private fun terminarVideo(evento: VideoRecordEvent.Finalize) {
        grabacion = null
        grabando = false
        aplicarFlash()
        rotacion = rotacion // Aplica el giro que haya ocurrido mientras grababa.
        val sirve = when (evento.error) {
            VideoRecordEvent.Finalize.ERROR_NONE,
            VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE,
            VideoRecordEvent.Finalize.ERROR_FILE_SIZE_LIMIT_REACHED,
            VideoRecordEvent.Finalize.ERROR_INSUFFICIENT_STORAGE -> true
            else -> false
        }
        if (sirve) {
            alGuardar(evento.outputResults.outputUri)
        } else {
            Log.e(ETIQUETA, "Video con error ${evento.error}", evento.cause)
            alFallar("No se pudo guardar el video")
        }
    }

    fun cerrar() {
        cerrada = true
        alcance.cancel()
        dueno.lifecycle.removeObserver(alSalir)
        grabacion?.stop()
        efecto?.close()
        hiloSello.quitSafely()
    }
}
