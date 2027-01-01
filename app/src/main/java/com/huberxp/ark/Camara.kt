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
import androidx.lifecycle.LifecycleOwner
import java.io.IOException
import java.util.concurrent.Executors

private const val ETIQUETA = "Ark"
private const val MAXIMO_EN_COLA = 12

// Viven con la app y no con la pantalla: si se cierra, las fotos pendientes se terminan de guardar.
private val recepcion = Executors.newSingleThreadExecutor()
private val trabajo = Executors.newSingleThreadExecutor()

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

    fun conectar(modoVideo: Boolean, frontal: Boolean) {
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

        val proporcion =
            if (modoVideo) AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
            else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
        val constructor = Preview.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(proporcion).build())
        vigilarLuz(constructor)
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
                // Usa el cuadro del instante del toque; si el celular no puede, toma la foto sin esperas.
                .setCaptureMode(ImageCapture.CAPTURE_MODE_ZERO_SHUTTER_LAG)
                .setJpegQuality(95)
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

    /** Mide si la escena está oscura, para el flash automático de los videos. */
    @OptIn(ExperimentalCamera2Interop::class)
    private fun vigilarLuz(constructor: Preview.Builder) {
        Camera2Interop.Extender(constructor).setSessionCaptureCallback(object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(s: CameraCaptureSession, p: CaptureRequest, r: TotalCaptureResult) {
                val iso = r.get(CaptureResult.SENSOR_SENSITIVITY) ?: 0
                val segundos = (r.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 0L) / 1e9
                val pideFlash = r.get(CaptureResult.CONTROL_AE_STATE) == CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED
                oscuro = pideFlash || iso * segundos > 30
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

    // ---- Foto ----
    fun tomarFoto() {
        val f = foto ?: return
        if (guardando >= MAXIMO_EN_COLA) return
        val m = marca() // Se toma la hora del momento en que se oprime el botón.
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
            ) { if (!sellada.compress(Bitmap.CompressFormat.JPEG, 94, it)) throw IOException("Falló la compresión") }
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
        grabacion?.stop()
        efecto?.close()
        hiloSello.quitSafely()
    }
}
