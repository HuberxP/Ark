#!/bin/bash
# Enfoque con la camara frontal simulada (la trasera no enfoca) y recorrido de letras y fondos
source .github/pruebas/utiles.sh
alto() { adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull -q /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1; python3 - "$1" <<'PY'
import re,sys,xml.etree.ElementTree as E
for n in E.parse('/tmp/ui.xml').getroot().iter('node'):
    if n.get('text')==sys.argv[1]:
        a=list(map(int,re.findall(r'\d+',n.get('bounds')))); print((a[1]+a[3])//2); break
PY
}
fila() { # texto, altura de la fila: desliza hasta encontrarlo
  for _ in 1 2 3 4 5 6; do
    adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull -q /sdcard/ui.xml /tmp/ui.xml >/dev/null 2>&1
    X=$(python3 - "$1" <<'PY'
import re,sys,xml.etree.ElementTree as E
for n in E.parse('/tmp/ui.xml').getroot().iter('node'):
    if sys.argv[1] in (n.get('text'),n.get('content-desc')):
        a=list(map(int,re.findall(r'\d+',n.get('bounds'))))
        if a[2]-a[0]>20: print((a[0]+a[2])//2)
        break
PY
)
    [ -n "$X" ] && { adb shell input tap $X $2; echo "fila '$1'" >> salida/pasos.txt; sleep 1; return; }
    adb shell input swipe 900 $2 350 $2 400; sleep 1
  done; echo "NO ENCONTRADO EN FILA: $1" >> salida/pasos.txt
}
instalar
adb shell am start -W -n $P/.MainActivity; sleep 12
tocar "Cambiar entre cámara trasera y frontal"; sleep 6
adb shell input tap 540 2195; sleep 5
adb shell input tap 300 800; sleep 0.2; cap 1_toque; sleep 3
adb shell "input tap 700 1000; input tap 540 2195"; sleep 0.3; cap 2_toque_y_foto; sleep 5
adb shell input swipe 700 1100 700 1100 1200; sleep 1; cap 3_fijo; adb shell input tap 540 2195; sleep 5; cap 3b_fijo_despues
tocar "Enfoque fijo"; sleep 2; cap 4_suelto
adb shell input swipe 700 1100 700 1100 1200; sleep 1; adb shell input keyevent HOME; sleep 2; abrir; sleep 3; cap 5_regreso
tocar "Video"; sleep 5; adb shell input swipe 700 1100 700 1100 1200; sleep 1; tocar "Grabar video"; sleep 4; cap 6_video; tocar "Detener video"; sleep 5; tocar "Foto"; sleep 4
tocar "Cambiar entre cámara trasera y frontal"; sleep 5
tocar "+ Lugar"; sleep 2; adb shell input text "Bodega%s3"; tocar "Fijar"; sleep 2
adb shell input tap 540 2195; sleep 4
tocar "Configuración"; sleep 3; YL=$(alto Letrero); YF=$(alto Clásico); echo "filas $YL $YF" >> salida/pasos.txt
for f in Clásico Seguridad "A color" Negro Blanco Difuminado Borde "Sin fondo"; do fila "$f" $YF; cap "f_$f"; done
adb shell input swipe 300 $YF 1000 $YF 200; sleep 1; adb shell input swipe 300 $YF 1000 $YF 200; sleep 1; adb shell input swipe 300 $YF 1000 $YF 200; sleep 1
fila Seguridad $YF
for e in Estampa Marcador Futuro Retro Titular Cómic Digital Pixel Carrera Máquina Elegante Universidad; do fila "$e" $YL; cap "l_$e"; done
fila Cómic $YL
tocar "Color cian"; tocar "Volver"; sleep 3; adb shell input tap 540 2195; sleep 4; cap 7_camara
adb emu rotate; sleep 3; adb shell input tap 540 2195; sleep 4; cap 8_acostado; adb emu rotate; adb emu rotate; adb emu rotate; sleep 2
tocar "Configuración"; sleep 2; tocar "Centrar los textos"; sleep 1; cap 9_izquierda; tocar "Volver"; sleep 2; adb shell input tap 540 2195; sleep 4
traer; exit 0
