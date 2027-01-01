package com.huberxp.ark

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.provider.MediaStore
import android.util.Log
import android.util.Size
import android.view.Surface
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraEffect
import androidx.camera.core.CameraSelector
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.Executors

private const val ETIQUETA = "Ark"

class Camara(
    private val contexto: Context,
    private val dueno: LifecycleOwner,
    private val vista: PreviewView,
    private val textos: () -> Textos,
    private val alGuardar: (Uri) -> Unit,
    private val alFallar: (String) -> Unit,
) {
    var lista by mutableStateOf(false)
        private set
    var ocupada by mutableStateOf(false)
        private set
    var grabando by mutableStateOf(false)
        private set
    var segundos by mutableStateOf(0L)
        private set
    var luz by mutableStateOf(false)
        private set
    var tieneLuz by mutableStateOf(false)
        private set

    private val principal = ContextCompat.getMainExecutor(contexto)
    private val trabajo = Executors.newSingleThreadExecutor()
    private val hiloSello = HandlerThread("sello").apply { start() }
    private var camara: androidx.camera.core.Camera? = null
    private var foto: ImageCapture? = null
    private var video: VideoCapture<Recorder>? = null
    private var efecto: OverlayEffect? = null
    private var grabacion: Recording? = null
    private var cerrada = false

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

    private fun enlazar(proveedor: ProcessCameraProvider, modoVideo: Boolean, frontal: Boolean) {
        proveedor.unbindAll()
        efecto?.close()
        efecto = null
        foto = null
        video = null
        luz = false

        val proporcion =
            if (modoVideo) AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY
            else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY
        val previa = Preview.Builder()
            .setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(proporcion).build())
            .build()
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
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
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
    }

    /** Graba la marca en los cuadros del video; se redibuja solo cuando el texto cambia. */
    private fun crearEfecto(): OverlayEffect {
        val e = OverlayEffect(CameraEffect.VIDEO_CAPTURE, 0, Handler(hiloSello.looper)) {
            Log.e(ETIQUETA, "Error al poner la marca en el video", it)
        }
        var anterior: Any? = null
        e.setOnDrawListener { cuadro ->
            val t = textos()
            val zona = cuadro.cropRect
            val clave = listOf(t, cuadro.size, zona.toShortString(), cuadro.rotationDegrees, cuadro.isMirroring)
            if (clave != anterior) {
                anterior = clave
                val lienzo = cuadro.overlayCanvas
                lienzo.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
                lienzo.save()
                lienzo.translate(zona.left.toFloat(), zona.top.toFloat())
                // El video se mostrará girado rotationDegrees; la marca se dibuja con el giro contrario.
                Sello.dibujarGirado(
                    lienzo, zona.width().toFloat(), zona.height().toFloat(),
                    -cuadro.rotationDegrees, cuadro.isMirroring, t
                )
                lienzo.restore()
            }
            true
        }
        return e
    }

    fun alternarLuz() {
        val c = camara ?: return
        luz = !luz
        c.cameraControl.enableTorch(luz)
    }

    fun acercar(factor: Float) {
        val c = camara ?: return
        val z = c.cameraInfo.zoomState.value ?: return
        c.cameraControl.setZoomRatio((z.zoomRatio * factor).coerceIn(z.minZoomRatio, z.maxZoomRatio))
    }

    // ---- Foto ----
    fun tomarFoto() {
        val f = foto ?: return
        if (ocupada) return
        ocupada = true
        val t = textos() // Se toma la hora del momento en que se oprime el botón.
        f.takePicture(trabajo, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val resultado = try {
                    Result.success(guardarFoto(image, t))
                } catch (e: IOException) {
                    Result.failure(e)
                } catch (e: OutOfMemoryError) {
                    Result.failure(e)
                } catch (e: RuntimeException) {
                    Result.failure(e)
                } finally {
                    image.close()
                }
                principal.execute {
                    ocupada = false
                    resultado.onSuccess(alGuardar).onFailure {
                        Log.e(ETIQUETA, "Foto no guardada", it)
                        alFallar("No se pudo guardar la foto")
                    }
                }
            }

            override fun onError(exception: ImageCaptureException) {
                Log.e(ETIQUETA, "Foto no tomada", exception)
                principal.execute {
                    ocupada = false
                    alFallar("No se pudo tomar la foto")
                }
            }
        })
    }

    private fun guardarFoto(imagen: ImageProxy, t: Textos): Uri {
        val giro = imagen.imageInfo.rotationDegrees
        val original = imagen.toBitmap()
        val acostada = giro % 180 != 0
        val w = if (acostada) original.height else original.width
        val h = if (acostada) original.width else original.height
        val sellada = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val lienzo = Canvas(sellada)
        lienzo.save()
        lienzo.translate(w / 2f, h / 2f)
        lienzo.rotate(giro.toFloat())
        lienzo.drawBitmap(original, -original.width / 2f, -original.height / 2f, Paint(Paint.FILTER_BITMAP_FLAG))
        lienzo.restore()
        original.recycle()
        Sello.dibujar(lienzo, w.toFloat(), h.toFloat(), t)

        val datos = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "${nombreArchivo("FOTO")}.jpg")
            put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Ark")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val galeria = contexto.contentResolver
        val uri = galeria.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, datos)
            ?: throw IOException("La galería no aceptó el archivo")
        try {
            val salida = galeria.openOutputStream(uri) ?: throw IOException("Sin acceso al archivo")
            salida.use {
                if (!sellada.compress(Bitmap.CompressFormat.JPEG, 94, it)) throw IOException("Falló la compresión")
            }
            galeria.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: IOException) {
            galeria.delete(uri, null, null)
            throw e
        } finally {
            sellada.recycle()
        }
        return uri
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
            put(MediaStore.MediaColumns.DISPLAY_NAME, nombreArchivo("VIDEO"))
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

    private fun nombreArchivo(tipo: String) =
        "${tipo}_" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS"))

    fun cerrar() {
        cerrada = true
        grabacion?.stop()
        efecto?.close()
        trabajo.shutdown()
        hiloSello.quitSafely()
    }
}
