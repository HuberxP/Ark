package com.huberxp.ark

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun PantallaAjustes(estado: Estado, volver: () -> Unit) {
    BackHandler(onBack = volver)
    val a = estado.ajustes
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = volver) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                Text("Configuración", style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
                Titulo("Estilo de la marca")
                Muestra(a)
                Fila("Letra") {
                    Estilo.entries.forEach { e ->
                        FilterChip(
                            selected = a.estilo == e,
                            onClick = { estado.cambiar { it.copy(estilo = e) } },
                            label = { Text(e.nombre, fontFamily = FontFamily(Font(e.titulo))) },
                        )
                    }
                }
                Fila("Fondo") {
                    Fondo.entries.forEach { f ->
                        FilterChip(
                            selected = a.fondo == f,
                            onClick = { estado.cambiar { it.copy(fondo = f) } },
                            label = { Text(f.nombre) },
                        )
                    }
                }
                Fila("Color") {
                    COLORES.forEach { (nombre, color) ->
                        val elegido = a.color == color
                        Box(
                            Modifier.size(44.dp).clip(CircleShape)
                                .border(if (elegido) 3.dp else 0.dp, if (elegido) Color.White else Color.Transparent, CircleShape)
                                .padding(6.dp).clip(CircleShape).background(Color(color))
                                .selectable(elegido, role = Role.RadioButton) { estado.cambiar { it.copy(color = color) } }
                                .semantics { contentDescription = "Color $nombre" },
                        )
                    }
                }
                Opcion("Centrar los textos", a.centrado) { v -> estado.cambiar { it.copy(centrado = v) } }
                Text("Tamaño del texto")
                Slider(a.escala, { v -> estado.cambiar { it.copy(escala = v) } }, valueRange = 0.7f..1.6f)

                Titulo("Abajo a la izquierda")
                Opcion("Fecha", a.fecha) { v -> estado.cambiar { it.copy(fecha = v) } }
                Opcion("Hora", a.hora) { v -> estado.cambiar { it.copy(hora = v) } }
                if (a.hora) Opcion("Formato de 24 horas", a.formato24) { v -> estado.cambiar { it.copy(formato24 = v) } }
                Opcion("Dirección (necesita internet)", a.direccion) { v -> estado.cambiar { it.copy(direccion = v) } }
                Opcion("Coordenadas GPS", a.coordenadas) { v -> estado.cambiar { it.copy(coordenadas = v) } }
                Opcion("Nombre de quien toma", a.persona) { v -> estado.cambiar { it.copy(persona = v) } }
                if (a.persona) {
                    OutlinedTextField(
                        a.nombrePersona,
                        { v -> estado.cambiar { it.copy(nombrePersona = v) } },
                        Modifier.fillMaxWidth(),
                        label = { Text("Nombre") },
                        singleLine = true,
                    )
                }
                Opcion("Modelo del celular (${Sello.modeloCelular()})", a.modelo) { v ->
                    estado.cambiar { it.copy(modelo = v) }
                }

                Titulo("Arriba a la derecha")
                a.campos.forEach { c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(c.nombre, Modifier.weight(1f))
                        IconButton(onClick = {
                            estado.cambiar { x -> x.copy(campos = x.campos.filter { it.id != c.id }) }
                        }) { Icon(Icons.Filled.Delete, "Eliminar ${c.nombre}") }
                    }
                }
                var nuevo by rememberSaveable { mutableStateOf("") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        nuevo, { nuevo = it }, Modifier.weight(1f),
                        label = { Text("Nueva categoría (Área, Pasillo…)") }, singleLine = true,
                    )
                    TextButton(
                        onClick = {
                            val nombre = nuevo.trim()
                            estado.cambiar { it.copy(campos = it.campos + Campo(nombre)) }
                            nuevo = ""
                        },
                        enabled = nuevo.isNotBlank(),
                    ) { Text("Agregar") }
                }

                Opcion("Sugerir los que ya usé", a.sugerencias) { v -> estado.cambiar { it.copy(sugerencias = v) } }

                Titulo("Cámara")
                Opcion("Foto HD: enfoca antes de cada toma (más lenta)", a.hd) { v -> estado.cambiar { it.copy(hd = v) } }

                Titulo("Escáner")
                Opcion("Marca de agua debajo de la hoja", a.marcaEscaneo) { v ->
                    estado.cambiar { it.copy(marcaEscaneo = v) }
                }
                Opcion("Aclarar el papel y enfocar la letra", a.limpiarEscaneo) { v ->
                    estado.cambiar { it.copy(limpiarEscaneo = v) }
                }
                Opcion("Guardar también en PDF", a.pdf) { v -> estado.cambiar { it.copy(pdf = v) } }

                Text(
                    "Ark\nCréditos: HuberxP",
                    Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/** Opciones que se deslizan hacia los lados, para no perder de vista el ejemplo. */
@Composable
private fun Fila(titulo: String, opciones: @Composable RowScope.() -> Unit) {
    Text(titulo, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = opciones,
    )
}

/** Marca de ejemplo con la configuración actual. */
@Composable
private fun Muestra(a: Ajustes) {
    val marca = Sello.marca(a, null).copy(
        detalles = listOfNotNull("Cra. 52D #72-32, Itagüí", a.nombrePersona.trim().ifEmpty { null }),
        lugares = listOf((a.campos.firstOrNull()?.nombre ?: "Lugar") to "A-12"),
    )
    Canvas(
        Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(12.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF9A8F80), Color(0xFF6D675F))))
    ) {
        drawIntoCanvas { Sello.dibujar(it.nativeCanvas, size.width, size.height, marca, lado = size.width) }
    }
}

@Composable
private fun Titulo(texto: String) {
    Text(
        texto, Modifier.padding(top = 24.dp, bottom = 4.dp),
        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun Opcion(texto: String, valor: Boolean, cambiar: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(valor, role = Role.Switch, onValueChange = cambiar).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(texto, Modifier.weight(1f))
        Switch(valor, null)
    }
}
