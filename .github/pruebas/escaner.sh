#!/bin/bash
source .github/pruebas/utiles.sh
# Toca lo primero que coincida con la lista de patrones y anota todo lo visible
paso() {
  adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull -q /sdcard/u.xml /tmp/u.xml >/dev/null 2>&1
  R=$(python3 - "$1" <<'PY'
import re,sys,xml.etree.ElementTree as E
PAT=[r'^got it$',r'while using the app',r'^(done|save|finish)$',r'^(next|apply)$',r'^add( \(?1\)?)?$',r'^select$',r'^(photo|image) taken',r'documento\.jpg',r'^photo',r'gallery|import']
try: nodos=list(E.parse('/tmp/u.xml').getroot().iter('node'))
except Exception as e: print('sin lectura',e,file=sys.stderr); sys.exit()
v=[(n.get('text') or n.get('content-desc'),n) for n in nodos if n.get('text') or n.get('content-desc')]
open('salida/pasos.txt','a').write(f"paso {sys.argv[1]} ({nodos[0].get('package') if nodos else '-'}): {[t for t,_ in v][:30]}\n")
for p in PAT:
    for t,n in v:
        if re.search(p,t.strip(),re.I) and n.get('enabled')=='true':
            a=list(map(int,re.findall(r'\d+',n.get('bounds')))); print((a[0]+a[2])//2,(a[1]+a[3])//2,t); sys.exit()
PY
)
  cap "paso_$1"; echo "   -> $R" >> salida/pasos.txt
  [ -n "$R" ] && adb shell input tap $(echo $R | cut -d' ' -f1,2)
  sleep 7
}
instalar; adb push .github/pruebas/documento.jpg /sdcard/Pictures/documento.jpg
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/documento.jpg >/dev/null
adb shell am start -W -n $P/.MainActivity; sleep 12
tocar "+ Lugar"; sleep 2; adb shell input text "A-12"; tocar "Fijar"; sleep 2
tocar "Configuración"; sleep 3; for _ in 1 2 3; do adb shell input swipe 540 1900 540 300 300; sleep 1; done; sleep 1
tocar "Marca de agua debajo de la hoja"; sleep 1; cap 0_opcion; tocar "Volver"; sleep 3
tocar "Escáner"; sleep 75
for n in 01 02 03 04 05 06 07 08 09 10 11 12; do
  paso $n
  adb shell ls /sdcard/Documents/Ark 2>/dev/null | grep -q pdf && break
done
sleep 5; cap final; traer; exit 0
