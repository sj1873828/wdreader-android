# wdreader

Lector nativo de libros electrónicos (EPUB, PDF, CBZ y CBR) con sincronización
WebDAV, lectura en voz alta (TTS), audiolibros y relatos, en Kotlin con
Jetpack Compose.

## Compilación

GitHub Actions compila la APK de publicación en cada cambio en `main`
(`.github/workflows/android-apk.yml`), la sube como artefacto y la publica en
GitHub Releases con la etiqueta de la versión. La compilación de publicación
usa minificación, reducción de recursos y compresión de PNG.

Si existen los secretos de firma (`ANDROID_KEYSTORE_BASE64` y compañía), la APK
se firma con esa clave; si no, el workflow aplica una firma temporal de reserva,
que puede pedir desinstalar la versión anterior antes de instalar.

## Privacidad

Sin telemetría ni analítica, sin informes de fallos, sin comprobación de
actualizaciones y sin servidor del desarrollador. La copia de seguridad de
Android está desactivada (`allowBackup=false`). La aplicación solo se conecta
a lo que configure o abra el usuario: su servidor WebDAV, el servicio de
traducción que configure y las páginas o imágenes que él abra.

## Versión

1.1 — optimización máxima y limpieza de privacidad: fuera los plugins de
Google Services y Secrets (Gemini/Firebase no se usaban), dependencias sin uso
eliminadas, `allowBackup=false`, PNG comprimidos en publicación y portadas sin
fundido para mayor fluidez en dispositivos antiguos.

— Ángel
