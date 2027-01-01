#!/bin/bash
# Recorrido corto: flash con la camara frontal simulada (la trasera del emulador no tiene flash)
source .github/pruebas/utiles.sh
instalar; adb shell am start -W -n $P/.MainActivity; sleep 15
tocar "Cambiar entre cámara trasera y frontal"; sleep 6
tocar "Flash Auto"; sleep 2; adb shell input tap 540 2195; sleep 6; cap 1_auto
tocar "Flash Máx"; sleep 2; adb shell input tap 540 2195; sleep 6; cap 2_max
tocar "Video"; sleep 6; adb shell dumpsys media.camera | grep -iE "torch|flash" | head -20 > salida/linterna.txt; tocar "Grabar video"; sleep 5; cap 3_video; tocar "Detener video"; sleep 6
tocar "Flash Auto"; sleep 1; tocar "Grabar video"; sleep 4; tocar "Detener video"; sleep 6
# Lugar con sugerencias: escribir, quitar y volver a abrir
tocar "+ Lugar"; sleep 2; adb shell input text "B-07"; tocar "Fijar"; sleep 1; tocar "Quitar Lugar"; sleep 1; tocar "+ Lugar"; sleep 2; cap 4_sugerencias; tocar "B-07"; sleep 2; cap 5_elegido
adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 8; cap 6_reabierta
traer; exit 0
