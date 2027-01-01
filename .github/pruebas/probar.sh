#!/bin/bash
# Recorre Ark en el emulador y guarda capturas, fotos, video y registro en salida/
mkdir -p salida; P=com.huberxp.ark
cap() { adb exec-out screencap -p > "salida/$1.png"; }
tocar() { # busca un texto o descripcion en pantalla y lo toca
  for _ in 1 2 3; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull -q /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
    XY=$(python3 - "$1" <<'PY'
import re,sys,xml.etree.ElementTree as E
try: r=E.parse('/tmp/ui.xml')
except Exception: sys.exit()
for n in r.iter('node'):
    if sys.argv[1] in (n.get('text'),n.get('content-desc')):
        a=list(map(int,re.findall(r'\d+',n.get('bounds')))); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
PY
)
    [ -n "$XY" ] && { adb shell input tap $XY; echo "toque '$1' en $XY" >> salida/pasos.txt; return 0; }
    sleep 2
  done
  echo "NO ENCONTRADO: $1" >> salida/pasos.txt; return 1
}
adb install -r app/build/outputs/apk/debug/app-debug.apk
for x in CAMERA RECORD_AUDIO ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION; do adb shell pm grant $P android.permission.$x; done
adb emu geo fix -75.599032 6.184512
adb logcat -c
adb shell am start -W -n $P/.MainActivity; sleep 15; adb emu geo fix -75.599032 6.184512; sleep 5; cap 1_inicio
tocar "+ Lugar"; sleep 3; adb shell input text "A-12"; sleep 2; cap 2_lugar; tocar "Fijar"; sleep 3
abrir() { adb shell am start -n $P/.MainActivity >/dev/null; sleep 2; } # por si algo saco la app de la pantalla
tocar "Configuración"; sleep 3; cap 3_ajustes
adb shell input swipe 540 1900 540 900 500; sleep 2; tocar "Nombre"; sleep 2; adb shell input text "Huber"; sleep 1; adb shell input keyevent 111; sleep 2; cap 4_ajustes_medio
adb shell input swipe 540 1700 540 300 300; sleep 1; adb shell input swipe 540 1700 540 300 300; sleep 2; cap 5_ajustes_abajo; tocar "Volver"; sleep 2; abrir
cap 6_camara
# Tres fotos seguidas: el boton no debe bloquearse
adb shell "input tap 540 2195; input tap 540 2195; input tap 540 2195"; sleep 8; cap 7_foto
# Acostado: la marca y los controles deben girar solos
adb emu rotate; sleep 4; cap 8_acostado; adb shell input tap 540 2195; sleep 6
tocar "Video"; sleep 6; tocar "Grabar video"; sleep 5; tocar "Detener video"; sleep 7
adb emu rotate; adb emu rotate; adb emu rotate; sleep 3
tocar "Grabar video"; sleep 5; cap 9_grabando; tocar "Detener video"; sleep 7
tocar "Cambiar entre cámara trasera y frontal"; sleep 6; tocar "Foto"; sleep 6; adb shell input tap 540 2195; sleep 5; cap 10_frontal
# Cada estilo, con una foto
tocar "Cambiar entre cámara trasera y frontal"; sleep 5
for e in Estampa Marcador Futuro Retro; do tocar "Configuración"; sleep 2; tocar "$e" || { adb shell input swipe 900 1100 200 1100 300; sleep 1; tocar "$e"; }; sleep 1; tocar "Volver"; sleep 3; adb shell input tap 540 2195; sleep 4; done; abrir
tocar "Escáner"; sleep 25; cap 11_escaner; adb shell input keyevent BACK; sleep 2
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 8; cap 12_reabierta
adb pull /sdcard/Pictures/Ark salida/fotos; adb pull /sdcard/Movies/Ark salida/videos; adb pull /sdcard/Documents/Ark salida/pdf
adb shell ls -laR /sdcard/Pictures/Ark /sdcard/Movies/Ark >> salida/pasos.txt 2>&1
adb logcat -d | grep -E "AndroidRuntime|FATAL|Ark|CameraX|OverlayEffect|Recorder|VideoCapture|GmsDocumentScan|DocumentScanner|MlKit|ModuleInstall|$P" | tail -900 > salida/registro.txt
exit 0
