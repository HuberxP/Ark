# Ark

Cámara para Android que pone marca de agua en fotos y videos.

- Abajo a la izquierda: fecha, hora, dirección, coordenadas, nombre y modelo del celular. Cada dato se activa o se quita en Configuración.
- Arriba a la derecha: categorías del lugar (Módulo, Área...). El valor queda fijo hasta que se quite.
- Las fotos quedan en `Pictures/Ark` y los videos en `Movies/Ark`.

Requiere Android 10 o superior.

## Instalar

Cada cambio en `main` compila la app. Descarga `Ark.apk` desde **Releases** en el celular.

La llave de firma no está en el repositorio. Se configura con los secretos `ARK_LLAVE_B64` y `ARK_LLAVE_CLAVE` de GitHub Actions; sin ellos, cada APK sale con una llave temporal y hay que desinstalar la versión anterior para actualizar.

Letra: Outfit (licencia SIL OFL, ver `licencias/`).

Créditos: HuberxP
