#!/bin/bash
# Recorrido de enfoque con la camara trasera simulada
source .github/pruebas/utiles.sh
instalar
adb shell dumpsys media.camera | grep -E "Device [0-9]+ maps|afAvailableModes|maxRegions|minimumFocusDistance" -A1 | head -40 > salida/camara.txt
adb shell am start -W -n $P/.MainActivity; sleep 15
adb shell input tap 540 2195; sleep 5; cap 1_normal
adb shell input tap 540 1000; sleep 0.3; cap 2_toque; sleep 3
adb shell input swipe 700 1100 700 1100 1200; sleep 1; cap 3_fijo; adb shell input tap 540 2195; sleep 5
adb shell input keyevent HOME; sleep 2; abrir; sleep 3; cap 4_regreso
adb shell input swipe 700 1100 700 1100 1200; sleep 2; tocar "Enfoque fijo"; sleep 1; cap 5_suelto
# Toque y disparo inmediato, mientras aun busca
adb shell "input tap 300 800; input tap 540 2195"; sleep 1; cap 6_mientras; sleep 5
tocar "Configuración"; sleep 2; adb shell input swipe 540 1900 540 300 300; sleep 1; adb shell input swipe 540 1900 540 300 300; sleep 2
tocar "Foto HD: enfoca antes de cada toma (más lenta)"; sleep 1; cap 7_opcion; tocar "Volver"; sleep 5
adb shell input tap 540 2195; sleep 7; cap 8_hd
tocar "Video"; sleep 5; adb shell input swipe 700 1100 700 1100 1200; sleep 1; tocar "Grabar video"; sleep 4; cap 9_video; tocar "Detener video"; sleep 5
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 8; adb shell input tap 540 2195; sleep 5; cap 91_reabierta
traer; exit 0
