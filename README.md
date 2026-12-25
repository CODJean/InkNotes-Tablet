# InkNotes — Cuaderno Digital estilo GoodNotes para Tablets Android

Aplicación nativa de Android (**Kotlin + Jetpack Compose + Hardware-Accelerated Ink Engine**) inspirada en GoodNotes, optimizada para tablets con stylus o dedo.

## Descargar APK

- **[Descargar InkNotes-Tablet.apk (v1.2.0)](https://github.com/CODJean/InkNotes-Tablet/releases/download/v1.2.0/InkNotes-Tablet.apk)**

## Novedades en `v1.2.0`

- **Inicio de sesión unificado con Google (`Cuenta Google`)**:
  - Un solo botón **"Iniciar sesión con Google"** (`Google Play Services Auth` + `AuthorizationClient`) tanto para **resumir PDFs con IA Gemini** como para **guardar cuadernos en Google Drive**, sin que otras personas tengan que copiar claves técnicas.
  - Solicita únicamente el permiso mínimo **`drive.file`** (InkNotes solo puede ver los archivos que él mismo crea, nunca el resto de tu Drive) y el scope **`generative-language`**.
  - Mantiene la **Carpeta Directa de Google Drive (SAF)** y la API Key manual como opciones avanzadas.
- **Vinculación opcional con Notion (`Notion`)**:
  - **100% opcional (apagada por defecto)**: tus apuntes solo se envían a Notion si conectas tu integración y lo eliges explícitamente.
  - Permite elegir cualquier **Página o Base de Datos** compartida con tu integración, enviar cualquier cuaderno con 1 toque (**manual**) o activar **Auto-Notion** únicamente en los cuadernos que quieras.
  - Detecta automáticamente el nombre de la columna título en español/inglés (`"Nombre"`, `"Título"`, `"Name"`), fragmenta textos largos (`<= 1900` caracteres) y resalta los resúmenes de IA como bloques *callout*.
- **Blindaje Antihackeo y Protección de Datos**:
  - **Cifrado en reposo AES-256-GCM** respaldado por hardware en **Android Keystore (`INKV1`)** para el índice de biblioteca, metadatos, páginas y fotos locales (migración automática transparente desde v1.1).
  - **Respaldos E2EE opcionales (`INKE2E1`)**: contraseña personal (`PBKDF2-HMAC-SHA256`, **120.000 iteraciones** + AES-256-GCM) para que tus copias `.inknotes.zip` en Google Drive sean ilegibles incluso si alguien accede a tu nube.
  - **Red endurecida (`NetworkGuard`)**: TLS 1.2/1.3 moderno únicamente, **sin credenciales en URL** (solo encabezados HTTP), sin redirecciones automáticas y lista blanca estricta de dominios HTTPS (`generativelanguage.googleapis.com`, `www.googleapis.com`, `oauth2.googleapis.com`, `api.notion.com`).
  - **Validación anti-exfiltración de URIs (`UriSecurityValidator`)**, auditoría de indicios de root, bloqueo por **PIN (PBKDF2-SHA256) + Huella/Biometría**, **anti-capturas (`FLAG_SECURE`)** y botón de emergencia **"Cerrar todas las sesiones y borrar tokens"**.

## Funciones principales (heredadas de `v1.0`–`v1.1`)

- Biblioteca estilo GoodNotes con **Carpetas Favoritas**, **exportación de carpetas como `.zip` de PDFs**, pestañas múltiples y plantillas vectoriales (*Blanco, Rayado, Cuadrícula, Puntos, Cornell, Planificador*).
- Motor de tinta ultra fluida con botón **"Escritura ON / Lectura (OFF)"**, modo **"Solo Stylus"** y **zoom de escritura de hasta 950%** (calibrado sobre el tamaño total de la foto al pulsar *"Enfocar foto"*).
- Apertura de PDFs con renderizado nítido por mosaicos (`PdfRenderer` tile), resúmenes IA con Gemini (PDF digital y escaneado), cámara/galería/recorte de apuntes y exportación vectorial a PDF.

## Nota de configuración para distribuidores (OAuth Google Cloud)

Si compilas tu propia versión del APK y quieres habilitar el botón nativo **"Iniciar sesión con Google"** para todos los usuarios:
1. Crea un proyecto en **Google Cloud Console** y habilita **Google Drive API** y **Generative Language API**.
2. En **Credenciales**, crea un ID de cliente OAuth de tipo **Android** con:
   - Nombre de paquete: `com.inknotes.tablet`
   - Huella SHA-1 de tu keystore de firma (la propia app muestra la huella SHA-1 activa en *Cuenta Google → Opciones avanzadas*).
3. Si aún no has registrado el OAuth Client ID, los usuarios pueden seguir usando **Carpeta Directa de Google Drive (SAF)** sin configuración ni claves.

## Instalación

1. Descarga **[InkNotes-Tablet.apk](https://github.com/CODJean/InkNotes-Tablet/releases/download/v1.2.0/InkNotes-Tablet.apk)** y ábrelo en tu tablet Android.
2. O instálalo por ADB: `adb install -r InkNotes-Tablet.apk`.

## Compilar desde código fuente

```powershell
$env:JAVA_HOME = "$env:LOCALAPPDATA\Android\jdk-17"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat testDebugUnitTest assembleDebug
```
