# InkNotes — Cuaderno Digital estilo GoodNotes + Samsung Notes para Tablets Android

Aplicación nativa de Android (**Kotlin + Jetpack Compose + Hardware-Accelerated Ink Engine**) que combina lo mejor de **GoodNotes** y **Samsung Notes**, optimizada para tablets con stylus o dedo.

## Descargar APK

- **[Descargar InkNotes-Tablet.apk (v1.3.2)](https://github.com/CODJean/InkNotes-Tablet/releases/download/v1.3.2/InkNotes-Tablet.apk)**

## Novedades en `v1.3.2`

- **Tachar para borrar mucho menos sensible** (ya no confunde la escritura normal con un tachón):
  - Exige un garabato rápido con **6 o más pasadas largas** de ida y vuelta (antes bastaban 4 pasadas cortas).
  - El tachón debe estar **encima** del trazo: varias pasadas tienen que cruzarlo o tocarlo y al menos la mitad del trazo debe quedar dentro del área tachada. Escribir letras al lado de otras (m, n, w, v, M, W…) ya no las borra.
  - Gestos lentos (más de ~2 s) nunca se consideran tachón.
  - Nuevo selector **Sensibilidad del tachón: Baja (por defecto) / Media / Alta** en *`✨ Ayuda`*, y el aviso recuerda que puedes usar *Deshacer*.

## Novedades en `v1.3.1`

- **Tamaño mínimo de trazo de `0.5 pt`**: disponible en el deslizador, chips rápidos (`0.5, 1, 2, 3.5, 5, 8.5, 14`), vista previa en vivo, indicador del dock (`0.5pt · 100%`), motor de tinta (`InkCanvasView`) y renderizador (`PaperRenderer`).
- **Relleno suave translúcido en rectángulos y figuras cerradas**:
  - Al trazar un rectángulo, óvalo o triángulo (con *Mantener → Figura* o desde *Formas*), se aplica un fondo de baja opacidad (`~11%`) del mismo color del borde para resaltar fórmulas y texto escrito.
  - El relleno se renderiza **debajo** de la escritura y cajas de texto, mientras que el borde con esquinas rectas nítidas (`MITER` / `SQUARE`) se dibuja **por encima** para lograr un contraste limpio.
  - Interruptor **"Relleno suave"** (activado por defecto) en el menú *Formas* y en *`✨ Ayuda`*.

## Novedades en `v1.3.0`

- **Corrección definitiva del bug de tinta invisible / que desaparecía al soltar**:
  - Seguimiento independiente por ID de puntero (`drawingPointerId` + `findPointerIndex`): aunque apoyes la palma antes o durante la escritura, el stylus tiene prioridad inmediata y la palma nunca bloquea ni borra el trazo.
  - Sincronización protegida por generación (`pageSyncGeneration`): las recomposiciones de Compose nunca sobrescriben trazos recién dibujados.
  - Redibujado síncrono de la capa seca para que la tinta quede fijada en el exacto fotograma en que levantas el lápiz.
- **Estudio de Escritura Pro (GoodNotes + Samsung Notes)**:
  - **6 herramientas de tinta**: *Pluma estilográfica* (presión), *Bolígrafo* (trazo uniforme), *Caligráfica* (plumín angular 35°), *Pincel*, *Lápiz* (grafito suave) y *Subrayador* translúcido.
  - **Tamaño (`1–60 pt`) y Opacidad (`15%–100%`)** con vista previa en vivo + **Pinceles Favoritos** de acceso rápido en 1 toque.
  - **Creador de Colores HSV + HEX** + 4 paletas curadas (*Tinta Clásica*, *Pastel GoodNotes*, *Neón Samsung*, *Tierra y Bosque*) y barra de colores personalizados.
  - **Borrador Inteligente**: modo *Trazo completo* o *Por zona*, deslizador de tamaño (`10–80 pt`), opción **"Borrar solo subrayador"** y **"Limpiar página"** (deshacible).
- **Ayuda de trazado y gestos inteligentes (`✨ Ayuda`)**:
  - **Estabilizador de escritura (`0%–100%`)** para suavizar el pulso al escribir sobre cristal.
  - **Mantener presionado → Figura perfecta** (*Línea con snap a 0°/45°/90°, Flecha, Círculo/Elipse, Triángulo y Rectángulo/Cuadrado*).
  - **Tachones para borrar** (*Scribble-to-erase*): garabatea en zig-zag sobre un trazo para eliminarlo sin cambiar al borrador.
  - **Enderezar subrayador automáticamente** en trazos horizontales o verticales.
- **4 Estilos visuales integrales** (icono de paleta en Biblioteca y Editor):
  - *Clásico Zafiro* (luminoso estilo GoodNotes), *Estudio Grafito* (oscuro estilo Samsung Notes), *Pastel Académico* y *Noche OLED*.
- **Dock flotante integral** en el editor con acceso directo a pinceles, favoritos, colores, `+`, grosor/opacidad y `Ayuda`.

## Todo lo incluido de versiones anteriores (`v1.0`–`v1.2`)

- **Zoom máximo de escritura al 950%** (calibrado sobre el tamaño total de cualquier foto con *"Enfocar foto"*), botón **Escritura ON / Lectura (OFF)** y modo **Solo Stylus**.
- **PDFs integrados** con renderizado por mosaico nítido al 950%, **exportación de cuadernos a PDF** y **exportación de carpetas como `.zip` de PDFs**, más **Carpetas Favoritas**.
- **Inicio de sesión unificado con Google** (Drive `drive.file` + IA Gemini para resumir PDFs digitales y escaneados).
- **Vinculación opcional con Notion (`100% opt-in`)**: manual o auto-sync por cuaderno hacia páginas o bases de datos.
- **Blindaje antihackeo**: bóveda local **AES-256-GCM (Android Keystore `INKV1`)**, respaldos **E2EE opcionales (`INKE2E1`, PBKDF2 120k)**, **PIN + Biometría**, anti-capturas (`FLAG_SECURE`), `NetworkGuard` TLS 1.2/1.3 y validación anti-exfiltración de URIs.

## Compilar desde código fuente

```powershell
$env:JAVA_HOME = "$env:LOCALAPPDATA\Android\jdk-17"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat testDebugUnitTest assembleDebug
```
