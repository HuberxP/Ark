package com.huberxp.ark

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.util.Size
import android.view.OrientationEventListener
import android.view.Surface
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.camera.view.PreviewView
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
    var textos by remember { mutableStateOf(estado.textos()) }

    val avisar: (String) -> Unit = { Toast.makeText(actividad, it, Toast.LENGTH_LONG).show() }
    val vista = remember {
        PreviewView(actividad).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
    }
    val camara = remember {
        Camara(actividad.applicationContext, actividad, vista, estado::textos, { ultima = it }, avisar)
    }

    DisposableEffect(Unit) {
        val sensor = object : OrientationEventListener(actividad) {
            override fun onOrientationChanged(o: Int) {
                if (o == ORIENTATION_UNKNOWN) return
                val nuevo = ((o + 45) / 90 * 90) % 360
                if (nuevo == grados) return
                grados = nuevo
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
    LaunchedEffect(modoVideo, frontal) { camara.conectar(modoVideo, frontal) }
    LaunchedEffect(estado.ajustes, estado.lugar) {
        while (true) {
            textos = estado.textos()
            delay(250)
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = camara::alternarLuz, enabled = camara.tieneLuz) {
                Text(if (camara.luz) "Luz: sí" else "Luz: no")
            }
            if (camara.grabando) {
                Text(
                    "● %02d:%02d".format(camara.segundos / 60, camara.segundos % 60),
                    color = Color(0xFFFF5A4F), fontWeight = FontWeight.Bold,
                )
            }
            IconButton(onClick = abrirAjustes, enabled = !camara.grabando) {
                Icon(Icons.Filled.Settings, "Configuración", tint = Color.White)
            }
        }

        // Datos del lugar: quedan fijos hasta tocar la X.
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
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
                    .pointerInput(Unit) { detectTransformGestures { _, _, zoom, _ -> camara.acercar(zoom) } }
            ) {
                AndroidView({ vista }, Modifier.fillMaxSize())
                Canvas(Modifier.fillMaxSize()) {
                    drawIntoCanvas {
                        Sello.dibujarGirado(
                            it.nativeCanvas, size.width, size.height, (360 - grados) % 360, false, textos
                        )
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            listOf(false to "Foto", true to "Video").forEach { (esVideo, nombre) ->
                TextButton(onClick = { modoVideo = esVideo }, enabled = !camara.grabando && !camara.ocupada) {
                    Text(
                        nombre,
                        color = if (modoVideo == esVideo) Color(0xFFFFC21A) else Color(0xFFB8C0C8),
                        fontWeight = if (modoVideo == esVideo) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Miniatura(actividad, ultima, avisar)
            Disparador(modoVideo, camara) {
                if (modoVideo) camara.alternarVideo() else camara.tomarFoto()
            }
            TextButton(
                onClick = { frontal = !frontal },
                enabled = !camara.grabando && !camara.ocupada,
            ) { Text("Girar") }
        }
    }

    estado.ajustes.campos.firstOrNull { it.id == editando }?.let { campo ->
        DialogoCampo(campo, estado) { editando = null }
    }
}

@Composable
private fun Disparador(modoVideo: Boolean, camara: Camara, alTocar: () -> Unit) {
    val activo = camara.lista && !camara.ocupada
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
    }
}

@Composable
private fun Miniatura(actividad: ComponentActivity, uri: Uri?, avisar: (String) -> Unit) {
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
            Image(it.asImageBitmap(), "Ver la última captura", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

@Composable
private fun DialogoCampo(campo: Campo, estado: Estado, cerrar: () -> Unit) {
    var texto by rememberSaveable(campo.id) { mutableStateOf(campo.valor) }
    AlertDialog(
        onDismissRequest = cerrar,
        title = { Text(campo.nombre) },
        text = {
            Column {
                OutlinedTextField(
                    texto, { texto = it }, Modifier.fillMaxWidth(),
                    label = { Text("Escribe o elige abajo") }, singleLine = true,
                )
                Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                    campo.opciones.forEach { o ->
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
