#!/bin/bash
source .github/pruebas/utiles.sh
instalar; adb push .github/pruebas/documento.jpg /sdcard/Pictures/documento.jpg
adb shell content call --uri content://media --method scan_volume --arg external_primary >/dev/null 2>&1
adb shell dumpsys package com.google.android.gms | grep -m1 versionName >> salida/pasos.txt
adb shell am start -W -n $P/.MainActivity; sleep 15; tocar "Aceptar"; cap 0_inicio
for n in 1 2 3 4; do abrir; tocar "Escáner"; sleep 30; cap 1_escaner_$n; adb shell dumpsys activity activities | grep -m1 topResumed >> salida/pasos.txt; adb shell dumpsys activity activities | grep -m1 topResumed | grep -q $P/ || break; done
adb shell uiautomator dump /sdcard/u.xml; adb pull /sdcard/u.xml salida/ui_1.xml
sleep 20; cap 2_escaner; adb shell uiautomator dump /sdcard/u.xml; adb pull /sdcard/u.xml salida/ui_2.xml
traer; exit 0
