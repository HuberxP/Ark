package com.huberxp.ark

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.util.Size
import android.view.HapticFeedbackConstants
import android.view.OrientationEventListener
import android.view.Surface
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.camera.view.PreviewView
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException

@Composable
fun PantallaCamara(actividad: ComponentActivity, estado: Estado, abrirAjustes: () -> Unit) {
    var modoVideo by rememberSaveable { mutableStateOf(false) }
    var frontal by rememberSaveable { mutableStateOf(false) }
    var ultima by remember { mutableStateOf<Uri?>(null) }
    var editando by rememberSaveable { mutableStateOf<String?>(null) }
    var grados by remember { mutableIntStateOf(0) }
    var giro by remember { mutableFloatStateOf(0f) }
    val giroSuave by animateFloatAsState(giro, label = "giro")
    val velo = remember { Animatable(0f) }
    var marca by remember { mutableStateOf(estado.marca()) }

    val avisar: (String) -> Unit = { Toast.makeText(actividad, it, Toast.LENGTH_LONG).show() }
    val vista = remember {
        PreviewView(actividad).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
    }
    val camara = remember {
        Camara(actividad.applicationContext, actividad, vista, estado::marca, { ultima = it }, avisar)
    }

    DisposableEffect(Unit) {
        val sensor = object : OrientationEventListener(actividad) {
            override fun onOrientationChanged(o: Int) {
                if (o == ORIENTATION_UNKNOWN) return
                val nuevo = ((o + 45) / 90 * 90) % 360
                if (nuevo == grados) return
                grados = nuevo
                giro += (-nuevo - giro).mod(360f).let { if (it > 180f) it - 360f else it } // Por el lado más corto.
                camara.rotacion = when (nuevo) {
                    90 -> Surface.ROTATION_270
                    180 -> Surface.ROTATION_180
                    270 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
            }
        }
        sensor.enable()
        onDispose {
            sensor.disable()
            camara.cerrar()
        }
    }
    LaunchedEffect(modoVideo, frontal, estado.ajustes.hd) { camara.conectar(modoVideo, frontal, estado.ajustes.hd) }
    LaunchedEffect(estado.ajustes.flash) { camara.flash = estado.ajustes.flash }
    LaunchedEffect(camara.enfoque) {
        val e = camara.enfoque ?: return@LaunchedEffect
        if (!e.fijo && e.estado != Enfoque.Estado.BUSCANDO) {
            delay(900)
            camara.ocultarEnfoque()
        }
    }
    LaunchedEffect(camara.disparos) {
        if (camara.disparos > 0) {
            velo.snapTo(0.85f)
            velo.animateTo(0f, tween(180))
        }
    }

    val recibirEscaneo = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val paginas = GmsDocumentScanningResult.fromActivityResultIntent(r.data)?.pages.orEmpty().map { it.imageUri }
        if (r.resultCode == Activity.RESULT_OK && paginas.isNotEmpty()) {
            estado.guardarEscaneo(paginas) { uri, mensaje ->
                if (uri != null) ultima = uri
                avisar(mensaje)
            }
        }
    }
    val abrirEscaner = {
        val opciones = GmsDocumentScannerOptions.Builder()
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL) // Con limpieza de manchas y sombras.
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setGalleryImportAllowed(true)
            .setPageLimit(20)
            .build()
        GmsDocumentScanning.getClient(opciones).getStartScanIntent(actividad)
            .addOnSuccessListener { recibirEscaneo.launch(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener {
                Log.e("Ark", "El escáner no abrió", it)
                avisar("El escáner no abrió. Revisa que tengas internet y actualiza los Servicios de Google Play.")
            }
        Unit
    }
    LaunchedEffect(estado.ajustes, estado.lugar) {
        while (true) {
            marca = estado.marca()
            delay(250)
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectorFlash(estado.ajustes.flash, camara.tieneLuz, giroSuave) { f -> estado.cambiar { it.copy(flash = f) } }
            if (camara.grabando) {
                Text(
                    "● %02d:%02d".format(camara.segundos / 60, camara.segundos % 60),
                    color = Color(0xFFFF5A4F), fontWeight = FontWeight.Bold,
                )
            }
            IconButton(onClick = abrirAjustes, enabled = !camara.grabando) {
                Icon(Icons.Filled.Settings, "Configuración", Modifier.rotate(giroSuave), tint = Color.White)
            }
        }

        // Datos del lugar: quedan fijos hasta tocar la X.
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (camara.enfoque?.fijo == true) {
                FilterChip(
                    selected = true,
                    onClick = camara::soltarEnfoque,
                    label = { Text("Enfoque fijo") },
                    trailingIcon = { Icon(Icons.Filled.Close, "Soltar el enfoque", Modifier.size(24.dp)) },
                )
            }
            estado.ajustes.campos.forEach { c ->
                val puesto = c.valor.isNotBlank()
                FilterChip(
                    selected = puesto,
                    onClick = { editando = c.id },
                    label = { Text(if (puesto) "${c.nombre}: ${c.valor}" else "+ ${c.nombre}", maxLines = 1) },
                    trailingIcon = if (!puesto) null else {
                        {
                            Icon(
                                Icons.Filled.Close, "Quitar ${c.nombre}",
                                Modifier.size(24.dp).clickable { estado.fijar(c.id, "") },
                            )
                        }
                    },
                )
            }
        }

        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(
                Modifier.aspectRatio(if (modoVideo) 9f / 16f else 3f / 4f)
                    // Un toque enfoca ese punto; dejar el dedo puesto fija el enfoque.
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { camara.enfocar(it.x, it.y, fijo = false) },
                            onLongPress = {
                                vista.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                camara.enfocar(it.x, it.y, fijo = true)
                            },
                        )
                    }
                    .pointerInput(Unit) { detectTransformGestures { _, _, zoom, _ -> camara.acercar(zoom) } }
            ) {
                AndroidView({ vista }, Modifier.fillMaxSize())
                Canvas(Modifier.fillMaxSize()) {
                    drawIntoCanvas {
                        Sello.dibujarGirado(
                            it.nativeCanvas, size.width, size.height, (360 - grados) % 360, false, marca
                        )
                    }
                    camara.enfoque?.let { e ->
                        val color = when (e.estado) {
                            Enfoque.Estado.BUSCANDO -> Color.White
                            Enfoque.Estado.LISTO -> Color(0xFFFFC21A)
                            Enfoque.Estado.FALLO -> Color(0xFFFF5A4F)
                        }
                        val centro = Offset(e.x, e.y)
                        drawCircle(color, 34.dp.toPx(), centro, style = Stroke(2.5.dp.toPx()))
                        if (e.fijo) drawCircle(color, 4.dp.toPx(), centro)
                    }
                    drawRect(Color.Black, alpha = velo.value) // Parpadeo que confirma la foto.
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            listOf(false to "Foto", true to "Video").forEach { (esVideo, nombre) ->
                TextButton(onClick = { modoVideo = esVideo }, enabled = !camara.grabando && camara.enVuelo == 0) {
                    Text(
                        nombre,
                        color = if (modoVideo == esVideo) Color(0xFFFFC21A) else Color(0xFFB8C0C8),
                        fontWeight = if (modoVideo == esVideo) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
            TextButton(
                onClick = abrirEscaner,
                enabled = !camara.grabando && camara.enVuelo == 0 && !estado.procesandoEscaneo,
            ) { Text("Escáner", color = Color(0xFFB8C0C8)) }
        }

        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Miniatura(actividad, ultima, camara.guardando > 0 || estado.procesandoEscaneo, giroSuave, avisar)
            Disparador(modoVideo, camara) {
                vista.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                if (modoVideo) {
                    camara.alternarVideo()
                } else {
                    camara.tomarFoto()
                }
            }
            IconButton(
                onClick = { frontal = !frontal },
                Modifier.size(56.dp).clip(CircleShape).background(Color(0xFF1E2731)),
                enabled = !camara.grabando && camara.enVuelo == 0,
            ) {
                Icon(
                    painterResource(R.drawable.ic_cambiar), "Cambiar entre cámara trasera y frontal",
                    Modifier.size(28.dp).rotate(giroSuave), tint = Color.White,
                )
            }
        }
    }

    estado.ajustes.campos.firstOrNull { it.id == editando }?.let { campo ->
        DialogoCampo(campo, estado) { editando = null }
    }
}

@Composable
private fun Disparador(modoVideo: Boolean, camara: Camara, alTocar: () -> Unit) {
    val activo = camara.lista
    val nombre = when {
        !modoVideo -> "Tomar foto"
        camara.grabando -> "Detener video"
        else -> "Grabar video"
    }
    Box(
        Modifier.size(76.dp).clip(CircleShape)
            .border(4.dp, if (activo) Color.White else Color.Gray, CircleShape)
            .clickable(enabled = activo, onClick = alTocar)
            .semantics { contentDescription = nombre },
        contentAlignment = Alignment.Center,
    ) {
        val forma = if (camara.grabando) RoundedCornerShape(6.dp) else CircleShape
        val color = when {
            modoVideo -> Color(0xFFFF3B30)
            activo -> Color.White
            else -> Color.Gray
        }
        Box(Modifier.size(if (camara.grabando) 30.dp else 58.dp).clip(forma).background(color))
        if (camara.esperandoEnfoque) CircularProgressIndicator(Modifier.size(76.dp), strokeWidth = 5.dp)
    }
}

@Composable
private fun Miniatura(actividad: ComponentActivity, uri: Uri?, trabajando: Boolean, giro: Float, avisar: (String) -> Unit) {
    var imagen by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(uri) {
        imagen = if (uri == null) null else withContext(Dispatchers.IO) {
            try {
                actividad.contentResolver.loadThumbnail(uri, Size(200, 200), null)
            } catch (e: IOException) {
                Log.w("Ark", "Sin miniatura", e)
                null
            }
        }
    }
    Box(
        Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF1E2731))
            .clickable(enabled = uri != null) {
                try {
                    actividad.startActivity(
                        Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    )
                } catch (e: ActivityNotFoundException) {
                    avisar("No hay una app para abrir el archivo")
                }
            }
    ) {
        imagen?.let {
            Image(it.asImageBitmap(), "Ver la última captura", Modifier.fillMaxSize().rotate(giro), contentScale = ContentScale.Crop)
        }
        if (trabajando) CircularProgressIndicator(Modifier.align(Alignment.Center).size(28.dp), strokeWidth = 3.dp)
    }
}

/** Selector grande de flash: apagado, automático o a toda luz. */
@Composable
private fun SelectorFlash(actual: Flash, disponible: Boolean, giro: Float, elegir: (Flash) -> Unit) {
    val opciones = listOf(
        Triple(Flash.NO, R.drawable.ic_flash_no, "No"),
        Triple(Flash.AUTO, R.drawable.ic_flash_auto, "Auto"),
        Triple(Flash.MAXIMO, R.drawable.ic_flash_max, "Máx"),
    )
    Row(
        Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xFF1E2731)).padding(4.dp)
            .alpha(if (disponible) 1f else 0.4f),
    ) {
        opciones.forEach { (valor, icono, nombre) ->
            val elegido = valor == actual
            val tono = if (elegido) Color(0xFF16202B) else Color.White
            Column(
                Modifier.size(64.dp, 50.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (elegido) Color(0xFFFFC21A) else Color.Transparent)
                    .selectable(elegido, enabled = disponible, role = Role.RadioButton) { elegir(valor) }
                    .semantics { contentDescription = "Flash $nombre" }
                    .rotate(giro),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(painterResource(icono), null, Modifier.size(22.dp), tint = tono)
                Text(nombre, color = tono, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun DialogoCampo(campo: Campo, estado: Estado, cerrar: () -> Unit) {
    var texto by rememberSaveable(campo.id) { mutableStateOf(campo.valor) }
    val guardados = if (estado.ajustes.sugerencias) campo.opciones else emptyList()
    val foco = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (guardados.isEmpty()) foco.requestFocus() }
    AlertDialog(
        onDismissRequest = cerrar,
        title = { Text(campo.nombre) },
        text = {
            Column {
                OutlinedTextField(
                    texto, { texto = it }, Modifier.fillMaxWidth().focusRequester(foco),
                    label = { Text(if (guardados.isEmpty()) "Escríbelo aquí" else "Escribe o elige abajo") }, singleLine = true,
                )
                Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                    guardados.forEach { o ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                o,
                                Modifier.weight(1f).clickable {
                                    estado.fijar(campo.id, o)
                                    cerrar()
                                }.padding(vertical = 14.dp),
                            )
                            IconButton(onClick = {
                                estado.cambiarCampo(campo.id) { it.copy(opciones = it.opciones - o) }
                            }) { Icon(Icons.Filled.Delete, "Borrar $o de la lista") }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                estado.fijar(campo.id, texto)
                cerrar()
            }) { Text("Fijar") }
        },
        dismissButton = {
            TextButton(onClick = {
                estado.fijar(campo.id, "")
                cerrar()
            }) { Text("Quitar") }
        },
    )
}
