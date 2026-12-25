# InkNotes — Cuaderno Digital estilo GoodNotes para Tablets Android

Aplicación nativa de Android (**Kotlin + Jetpack Compose + Hardware-Accelerated Ink Engine**) inspirada en GoodNotes, optimizada para tablets con stylus o dedo.

## Descargar APK

Puedes descargar la última versión compilada directamente desde GitHub Releases:

- **[Descargar InkNotes-Tablet.apk (v1.1.0)](https://github.com/CODJean/InkNotes-Tablet/releases/download/v1.0.0/InkNotes-Tablet.apk)**

## Funciones principales

- **Estilo GoodNotes para Tablets**:
  - Biblioteca con carpetas, **sección dedicada de Carpetas Favoritas**, portadas personalizables, cuadernos favoritos, búsqueda y **pestañas superiores** para abrir varios cuadernos y PDFs a la vez.
  - **Exportar carpetas como `.zip` de PDFs**: convierte todos los cuadernos de una carpeta a PDFs individuales empaquetados en un único archivo `.zip` (guardar o compartir).
  - Plantillas vectoriales: *Blanco, Rayado, Cuadrícula, Puntos, Cornell, Planificador* en tonos *Blanco, Crema GoodNotes (`#FDFBF0`) y Oscuro*.
  - Barra doble de herramientas: **Pluma estilográfica** (presión/velocidad), **Bolígrafo**, **Pincel**, **Subrayador**, **Borrador** (trazo o zona), **Formas**, **Lazo**, **Cuadros de Texto** y **Puntero Láser**.
- **Seguridad reforzada (`v1.1.0`)**:
  - **Bloqueo por PIN (PBKDF2-HMAC-SHA256 con salt aleatorio de 16 bytes y 65.536 iteraciones)** + **Biometría (Huella / Rostro)** tanto para abrir la app como para proteger carpetas y cuadernos individuales.
  - Modo opcional **Anti-capturas (`FLAG_SECURE`)** y **auto-bloqueo al salir de la app**.
  - `EncryptedSharedPreferences` (**AES-256-GCM**), `android:allowBackup="false"`, `data_extraction_rules.xml`, red solo HTTPS (`cleartextTrafficPermitted="false"`), protección contra **Zip-Slip / Zip-Bomb** al importar respaldos y limpieza automática de archivos temporales.
- **Escritura Ultra Fluida + Toggle ON/OFF**:
  - Botón **"Escritura ON / Lectura (OFF)"** y modo **"Solo Stylus"** para apoyar la palma.
  - Motor `InkCanvasView` con `requestUnbufferedDispatch`, puntos históricos, `MotionEventPredictor`, curvas Bézier cuadráticas y caché de capa seca.
- **Zoom máximo de escritura al 950%**:
  - Zoom global de página/PDF estrictamente limitado de **50% a 950%**.
  - **Enfoque de foto (100%–950%)**: al tocar cualquier foto/captura y pulsar *"Enfocar foto"*, el 100% se calibra sobre el **tamaño total de la foto** y permite escribir encima hasta exactamente el **950% del tamaño total de la foto**.
- **PDFs integrados + Exportación PDF**:
  - Abre PDFs con renderizado por mosaico (`PdfRenderer` tile) nítido incluso al 950% de zoom y exporta cuadernos como PDFs vectoriales.
- **Resúmenes IA de PDFs (Google Gemini API)**:
  - Panel lateral **Resumen IA** (*Página actual*, *Rango*, *Documento completo*) con modos *Resumen de estudio*, *Esquema Cornell*, *Flashcards* y *Explicación fácil*. Soporta PDFs digitales (`PDFBox-Android`) y escaneados (multimodal JPEG `inline_data`).
- **Fotos y capturas dentro de los apuntes**:
  - Tomar foto con cámara, insertar desde galería y **Capturar recorte del apunte**.
- **Conexión con Google Drive (doble modo)**:
  1. **Carpeta Directa (SAF, sin claves)**: respalda `.inknotes.zip` y `.pdf` con 1 toque.
  2. **Google Drive Cloud REST API v3**: sube, lista y descarga cuadernos en `"InkNotes Cuadernos"` con token OAuth (`drive.file`).

## Instalación en tu tablet Android

1. Descarga **[InkNotes-Tablet.apk](https://github.com/CODJean/InkNotes-Tablet/releases/download/v1.0.0/InkNotes-Tablet.apk)** y ábrelo en tu tablet (habilita *"Instalar apps desconocidas"* si Android lo solicita).
2. O instálalo por ADB:
   ```powershell
   adb install -r InkNotes-Tablet.apk
   ```

## Compilar desde código fuente

```powershell
$env:JAVA_HOME = "$env:LOCALAPPDATA\Android\jdk-17"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat testDebugUnitTest assembleDebug
```
