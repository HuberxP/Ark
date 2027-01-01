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
instalar() {
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  for x in CAMERA RECORD_AUDIO ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION; do adb shell pm grant $P android.permission.$x; done
  adb emu geo fix -75.599032 6.184512; adb logcat -c
}
abrir() { adb shell am start -n $P/.MainActivity >/dev/null; sleep 2; }
traer() {
  adb pull /sdcard/Pictures/Ark salida/fotos; adb pull /sdcard/Movies/Ark salida/videos; adb pull /sdcard/Documents/Ark salida/pdf
  adb shell ls -laR /sdcard/Pictures/Ark /sdcard/Movies/Ark /sdcard/Documents/Ark >> salida/pasos.txt 2>&1
  adb logcat -d | grep -E "AndroidRuntime|FATAL|Ark|CameraX|OverlayEffect|DocumentScanner|MlKit|$P" | tail -900 > salida/registro.txt
}
