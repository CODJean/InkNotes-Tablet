# InkNotes — Cuaderno Digital estilo GoodNotes + Samsung Notes para Tablets Android

Aplicación nativa de Android (**Kotlin + Jetpack Compose + Hardware-Accelerated Ink Engine**) que combina lo mejor de **GoodNotes** y **Samsung Notes**, optimizada para tablets con stylus o dedo.

## Descargar APK

- **[Descargar InkNotes-Tablet.apk (v1.4.3)](https://github.com/CODJean/InkNotes-Tablet/releases/download/v1.4.3/InkNotes-Tablet.apk)**

## Novedades en `v1.4.3`

- **Carpetas dentro de carpetas (subcarpetas ilimitadas)**:
  - Crea subcarpetas dentro de cualquier carpeta desde **`+ Nuevo → Nueva Subcarpeta`**, el enlace **`+ Nueva subcarpeta`** en la ruta de navegación, o el menú **`⋮ → Crear subcarpeta aquí`** de cada tarjeta.
  - **Barra de navegación jerárquica (*breadcrumbs*)** (`Inicio › Universidad › Semestre 2 › Cálculo II`) para volver a cualquier nivel en 1 toque; el botón Atrás de Android también sube un nivel.
  - **Mover carpetas y cuadernos** (`⋮ → Mover a carpeta…`) con vista en árbol indentada y protección automática anti-ciclos (impide mover una carpeta dentro de sí misma o de sus subcarpetas).
  - **Conteo recursivo, búsqueda y seguridad heredada**: cada carpeta muestra el número de subcarpetas y cuadernos totales; el bloqueo con PIN/Huella de una carpeta padre protege también a sus subcarpetas; eliminar una carpeta intermedia sube su contenido un nivel sin borrar tus notas.
  - **Exportación `.zip` de PDFs recursiva**: al exportar o compartir una carpeta en ZIP se incluyen los PDFs de sus subcarpetas conservando su estructura interna.

## Novedades en `v1.4.2`

- **Ocultar / mostrar los cuadros flotantes de herramientas**:
  - Botón de contraer (`^`) en la cápsula izquierda, opción **"Ocultar barra flotante ahora"** en *Personalizar* e icono de ojo en la barra superior para ocultar por completo las cápsulas de pinceles, colores y la mini cápsula inferior sin desactivar la escritura.
  - Cuando están ocultas aparece una pequeña pastilla flotante (`Mostrar barra`) con el nombre y color de la herramienta activa para recuperarlas en 1 toque.
- **Borrador con retorno automático opcional**:
  - Nuevo interruptor **"Volver a la herramienta anterior"** dentro del diálogo *Borrador Inteligente* (desactivado por defecto).
  - Al activarlo, después de borrar un trazo o zona, regresa automáticamente a tu pluma, lápiz o subrayador anterior conservando exactamente su grosor y opacidad (incluso si cambiaste entre *Trazo completo* y *Por zona*).
- **Captura directa con la herramienta de Selección / Lazo**:
  - Al rodear cualquier zona del cuaderno o PDF con la herramienta **Lazo**, ahora se mantiene visible el área seleccionada (incluso sobre PDFs sin trazos) y aparece una barra flotante con **"Tomar captura"** (además de *Eliminar* y *Cancelar*).
  - Al capturar se oculta el borde punteado antes de renderizar la imagen (aprovechando el mosaico PDF nítido si hay zoom) y se abre el menú para insertarla en la página actual, en una nueva página, en **Galería** o en una carpeta elegida.
  - Tocar el icono activo de **Lazo** también abre el menú rápido *Selección y Captura*.

## Novedades en `v1.4.1`

- **Corrección del error `Google Sign-In` (`ApiException: 10`)**:
  - Ahora, cuando Google Play Services no tiene registrado el cliente OAuth SHA-1 del dispositivo, InkNotes abre automáticamente el **selector nativo de cuentas Google del sistema** (`AccountManager`), conectando tu cuenta `@gmail.com` sin bloqueos ni mensajes de error de desarrollador.
  - Desde la tarjeta de cuenta conectada puedes **vincular tu carpeta de Google Drive en 1 toque** (0 claves) y **activar IA Gemini en 2 toques** (abrir Google AI Studio + pegar clave desde el portapapeles, también disponible directamente dentro del panel de Resumen IA).
  - Se añadió soporte completo de **OAuth 2.0 PKCE en navegador del sistema** (`S256` + servidor loopback `127.0.0.1` + renovación automática con `refresh_token`) para sincronizar con la nube de Drive API v3 sin depender de SHA-1.
- **Inicio de sesión con Notion (`OAuth 2.0` + ventana integrada)**:
  - Se reemplazó el campo de token suelto en la pantalla principal de Notion por un flujo limpio de **"Iniciar sesión con Notion"** con soporte **OAuth 2.0 oficial** (navegador externo compatible con Google/Apple/Email y ventana integrada que detecta el callback automáticamente y cambia al navegador si eliges Google/Apple).
  - Nueva tarjeta de sesión activa en Notion con nombre del workspace, usuario/correo, actualización de páginas, re-autorización y cierre de sesión, más auto-selección de la primera página/base de datos autorizada.
  - Opción guiada rápida en 2 toques (portapapeles) cuando no se ha configurado todavía una app pública OAuth de Notion (no se incluyen secretos compartidos en el repositorio público).

## Novedades en `v1.4.0`

- **Barra de herramientas ilustrada, movible y personalizable** (diseño de doble cápsula oscura con herramientas realistas):
  - **Cápsula izquierda**: ilustraciones vectoriales naturales de pluma, subrayador biselado, pincel, **lápiz de madera con grafito**, caligráfica, bolígrafo, formas, borrador de goma bicolor, lazo, texto y láser; la herramienta activa se eleva suavemente.
  - **Arrastrable (`⋮⋮`)** a cualquier parte de la pantalla (doble toque para centrar) + menú de personalización para reordenar, ocultar/mostrar herramientas y alternar modo compacto o cápsula inferior.
  - **Cápsula derecha**: cuadrícula `2 × 5` de colores con check `✓`, disco arcoíris de **Rueda Cromática 2D**, ranura personalizada `+`, botón de **8 paletas** y puntos paginadores para deslizar entre paletas.
  - **Cápsula inferior rápida** (`Borrar`, `Deshacer`, `Rehacer`), **regla lateral derecha** para saltar rápido de página y botón **Lienzo limpio**.
- **Tamaños de papel configurables y Pizarra sin final (`∞`)**:
  - `A4`, `A3`, `A5`, `Carta`, `Oficio`, `Tablet 16:10`, `Cuadrado 1:1` y **`Pizarra sin final`** con plantilla (cuadrícula/puntos/rayado) infinita al desplazarte y exportación PDF ajustada automáticamente al contenido.
- **Lápiz de grafito realista**: textura procedural de grano de papel (`BitmapShader`) modulada por presión e inclinación con halo suave de grafito seco.
- **24 Figuras vectoriales + detección compleja al mantener (`Hold-to-Shape`)**:
  - Flecha con relleno (`BLOCK_ARROW`), Flecha doble, **Resistencia (Ω)**, Condensador, Bobina/Inductor, Diodo, Fuente DC (`+/-`), Tierra (`GND`), Ejes `X/Y`, Onda senoidal, Rectángulo redondeado, Triángulo rectángulo, Rombo, Paralelogramo, Pentágono, Hexágono, Estrella, Cilindro y Bocadillo.
- **Fotos interactivas**: muévelas y redimensiónalas directamente sobre el lienzo con sus 4 tiradores de esquina, más **recorte interactivo** (`Recortar`) con proporciones `Libre`, `1:1`, `4:3` y `16:9`.
- **Guardar capturas en el dispositivo**: en el diálogo de recorte puedes guardar directamente en **Galería (`Imágenes/InkNotes`)** o elegir cualquier carpeta.
- **Cambio continuo de página al subir o bajar**: las páginas adyacentes se apilan verticalmente y se cambian suavemente al desplazarte sin tener que pulsar flechas.

## Novedades en `v1.3.3`

- **Corrección definitiva de la tinta que desaparecía al hacer zoom o desplazar la página**:
  - Se eliminó el bloqueo de `dryCache` en `InkCanvasView`: ahora el estado `isViewportTransforming` se libera al soltar el gesto o al terminar cada trazo/forma/borrado, evitando que los trazos hechos con zoom distinto de `100%` desaparezcan hasta cambiar de página.
  - Umbral de estabilidad de *Mantener → Figura* adaptado a la densidad de pantalla (`dp`) para evitar reinicios por micro-temblor en tablets de alta resolución.
- **Nuevo detector multiángulo de garabatos (*Tachar para borrar*)**:
  - Rechaza escritura cursiva alta (como `"hola"` en un solo trazo con altura > ancho), rectángulos cerrados y lazos dobles (`"ee"`) en todas las sensibilidades.
  - Detecta correctamente tachones horizontales y **diagonales** de muñeca en 8 ángulos (`0°–157.5°`).
- **Correcciones visuales detectadas en la grabación**:
  - Encabezado de **"Guía de InkNotes"** ajustado dentro de la franja superior de la plantilla Cornell (con migración automática que conserva tus trazos).
  - Avisos inferiores (*Snackbar*) centrados y elevados por encima de `< Página X / Y >`.
  - Mejor borde de contraste en botones/muestras de color oscuro dentro de los temas oscuros (*Estudio Grafito* y *Noche OLED*).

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
