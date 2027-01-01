# Ark

Cámara para Android que pone marca de agua en fotos y videos.

- Abajo a la izquierda: fecha, hora, dirección, coordenadas, nombre y modelo del celular. Cada dato se activa o se quita en Configuración.
- Arriba a la derecha: Lugar y otras categorías (Área, Pasillo...). El valor queda fijo hasta que se quite.
- Trece letras, ocho fondos y diez colores para la marca, con texto centrado o a la izquierda.
- Flash apagado, automático o al máximo.
- Espera a que la imagen esté nítida antes de disparar. Un toque enfoca; dejar el dedo puesto fija el enfoque. Modo Foto HD en Configuración.
- Escáner de documentos: encuentra los bordes, toma la foto solo, limpia el papel y guarda imagen y PDF. La marca de agua es opcional y va debajo de la hoja. Usa Google Play Services y necesita internet la primera vez.
- Fotos y escaneos en `Pictures/Ark`, videos en `Movies/Ark` y PDF en `Documents/Ark`.

Requiere Android 10 o superior.

## Instalar

Cada cambio en `main` compila la app. Descarga `Ark.apk` desde **Releases** en el celular.

La llave de firma no está en el repositorio. Se configura con los secretos `ARK_LLAVE_B64` y `ARK_LLAVE_CLAVE` de GitHub Actions; sin ellos, cada APK sale con una llave temporal y hay que desinstalar la versión anterior para actualizar.

Letras: Bungee, Black Ops One, Permanent Marker, Audiowide, Righteous, Anton, Bangers, Orbitron, Press Start 2P, Racing Sans One, Special Elite, Lobster, Graduate, Barlow Condensed, Chakra Petch y Outfit (licencias en `licencias/`).

Créditos: HuberxP
