package com.huberxp.ark

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

private val colores = darkColorScheme(
    primary = Color(0xFFFFC21A),
    onPrimary = Color(0xFF16202B),
    secondaryContainer = Color(0xFF4A3B0C),
    onSecondaryContainer = Color(0xFFFFE08A),
    background = Color.Black,
    surface = Color(0xFF10161D),
)

private val permisos = arrayOf(
    Manifest.permission.CAMERA,
    Manifest.permission.RECORD_AUDIO,
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION,
)

class MainActivity : ComponentActivity() {
    private val estado: Estado by viewModels()
    private var conCamara by mutableStateOf(false)

    private val pedir = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        revisar()
        estado.iniciarUbicacion()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val barras = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(barras, barras) // Hora y batería en blanco sobre el fondo negro.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        revisar()
        if (savedInstanceState == null && permisos.any { !tiene(it) }) pedir.launch(permisos)

        setContent {
            MaterialTheme(colorScheme = colores, typography = tipografia) {
                var enAjustes by rememberSaveable { mutableStateOf(false) }
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    if (conCamara) {
                        PantallaCamara(this@MainActivity, estado) { enAjustes = true }
                    } else {
                        SinPermiso()
                    }
                    if (enAjustes) {
                        PantallaAjustes(estado) {
                            enAjustes = false
                            estado.detenerUbicacion()
                            estado.iniciarUbicacion()
                        }
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        revisar()
        estado.iniciarUbicacion()
    }

    override fun onStop() {
        estado.detenerUbicacion()
        super.onStop()
    }

    private fun tiene(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun revisar() {
        conCamara = tiene(Manifest.permission.CAMERA)
    }

    @Composable
    private fun SinPermiso() {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Ark necesita permiso para usar la cámara.", color = Color.White)
            Button(onClick = { pedir.launch(permisos) }) { Text("Dar permiso") }
            TextButton(onClick = {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
                )
            }) { Text("Abrir permisos del celular") }
        }
    }
}
