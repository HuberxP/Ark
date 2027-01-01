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
instalar; adb logcat -G 16M
adb shell am start -W -n $P/.MainActivity; sleep 12
tocar "Cambiar entre cámara trasera y frontal"; sleep 6
# Toca, espera a que termine de buscar y dispara: si quedo desenfocada, Ark debe esperar antes de la foto
for k in 1 2 3 4 5 6; do adb shell input tap $((200+k*100)) 900; sleep 1.5; adb shell log -t Ark "--- boton $k"; cap "t_$k"; adb shell input tap 540 2195; sleep 7; done
adb shell input swipe 700 1100 700 1100 1200; sleep 3; cap 3_fijo; tocar "Enfoque fijo"; sleep 1
adb logcat -d | grep -E " Ark +:" > salida/enfoque.txt
traer; exit 0
