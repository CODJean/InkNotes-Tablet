package com.inknotes.tablet.model

import kotlinx.serialization.Serializable
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()

@Serializable
data class FolderItem(
    val id: String = newId(),
    val name: String,
    val parentFolderId: String? = null,
    val colorHex: Long = 0xFF3B82F6,
    val isFavorite: Boolean = false,
    val isLocked: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

object FolderHierarchy {
    fun buildBreadcrumbPath(folders: List<FolderItem>, currentFolderId: String?): List<FolderItem> {
        if (currentFolderId.isNullOrBlank()) return emptyList()
        val byId = folders.associateBy { it.id }
        val path = mutableListOf<FolderItem>()
        val visited = mutableSetOf<String>()
        var cursorId: String? = currentFolderId
        while (cursorId != null && visited.add(cursorId)) {
            val folder = byId[cursorId] ?: break
            path.add(folder)
            cursorId = folder.parentFolderId
        }
        return path.asReversed()
    }

    fun formatFolderPath(folders: List<FolderItem>, folderId: String?): String =
        buildBreadcrumbPath(folders, folderId).joinToString(" / ") { it.name }

    fun formatParentPath(folders: List<FolderItem>, folder: FolderItem): String {
        val parentId = folder.parentFolderId ?: return ""
        return formatFolderPath(folders, parentId)
    }

    fun collectDescendantFolderIds(folders: List<FolderItem>, rootFolderId: String): Set<String> {
        val childrenByParent = folders.groupBy { it.parentFolderId }
        val result = linkedSetOf<String>()
        val queue = ArrayDeque<String>()
        result.add(rootFolderId)
        queue.addLast(rootFolderId)
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            childrenByParent[id].orEmpty().forEach { child ->
                if (result.add(child.id)) {
                    queue.addLast(child.id)
                }
            }
        }
        return result
    }

    fun canMoveFolderTo(
        folders: List<FolderItem>,
        folderIdToMove: String,
        targetParentId: String?
    ): Boolean {
        if (targetParentId == null) return true
        val subtree = collectDescendantFolderIds(folders, folderIdToMove)
        return targetParentId !in subtree
    }

    fun relativeSubpathSegments(
        folders: List<FolderItem>,
        ancestorFolderId: String,
        targetFolderId: String?
    ): List<String> {
        if (targetFolderId == null || targetFolderId == ancestorFolderId) return emptyList()
        val path = buildBreadcrumbPath(folders, targetFolderId)
        val idx = path.indexOfFirst { it.id == ancestorFolderId }
        if (idx < 0) return emptyList()
        return path.subList(idx + 1, path.size).map { it.name }
    }

    fun countFolderContents(
        folders: List<FolderItem>,
        notebooks: List<NotebookMeta>,
        folderId: String
    ): Pair<Int, Int> {
        val directSubfolders = folders.count { it.parentFolderId == folderId }
        val subtreeIds = collectDescendantFolderIds(folders, folderId)
        val recursiveNotebooks = notebooks.count { it.folderId in subtreeIds }
        return directSubfolders to recursiveNotebooks
    }

    fun isEffectivelyLocked(folders: List<FolderItem>, folderId: String?): Boolean =
        buildBreadcrumbPath(folders, folderId).any { it.isLocked }

    fun orderedFolderTree(
        folders: List<FolderItem>,
        excludeSubtreeOf: String? = null
    ): List<Pair<FolderItem, Int>> {
        val excluded = if (excludeSubtreeOf != null) {
            collectDescendantFolderIds(folders, excludeSubtreeOf)
        } else {
            emptySet()
        }
        val remaining = folders.filterNot { it.id in excluded }
        val remainingIds = remaining.map { it.id }.toSet()
        val childrenByParent = remaining.groupBy { f ->
            val pid = f.parentFolderId
            if (pid != null && pid in remainingIds) pid else null
        }
        val ordered = mutableListOf<Pair<FolderItem, Int>>()
        val visited = mutableSetOf<String>()

        fun visit(parentId: String?, depth: Int) {
            childrenByParent[parentId].orEmpty()
                .sortedBy { it.name.lowercase() }
                .forEach { folder ->
                    if (visited.add(folder.id)) {
                        ordered.add(folder to depth)
                        visit(folder.id, depth + 1)
                    }
                }
        }
        visit(null, 0)
        return ordered
    }
}

@Serializable
enum class CoverStyle(
    val label: String,
    val primaryHex: Long,
    val spineHex: Long,
    val accentHex: Long,
    val isDarkText: Boolean = false
) {
    CLASSIC_NAVY("Azul Clásico", 0xFF1E3A8A, 0xFF0F2157, 0xFF93C5FD),
    SAGE_GREEN("Verde Salvia", 0xFF3D6B59, 0xFF28483C, 0xFFA7F3D0),
    TERRACOTTA("Terracota", 0xFFB85D43, 0xFF883E2B, 0xFFFED7AA),
    KRAFT_PAPER("Papel Kraft", 0xFFD4B895, 0xFFA68966, 0xFF4A3728, isDarkText = true),
    LAVENDER("Lavanda", 0xFF6D5BAE, 0xFF4B3D80, 0xFFDDD6FE),
    CHARCOAL_DARK("Grafito", 0xFF27272A, 0xFF18181B, 0xFFE4E4E7),
    ROYAL_PURPLE("Púrpura", 0xFF581C87, 0xFF3B0764, 0xFFE9D5FF)
}

@Serializable
enum class PaperTemplate(val label: String) {
    BLANK("Blanco"),
    RULED("Rayado"),
    GRID("Cuadrícula"),
    DOTTED("Puntos"),
    CORNELL("Cornell"),
    PLANNER("Planificador")
}

@Serializable
enum class PaperTone(
    val label: String,
    val backgroundHex: Long,
    val lineHex: Long,
    val marginHex: Long,
    val defaultInkHex: Long
) {
    PURE_WHITE(
        label = "Blanco",
        backgroundHex = 0xFFFFFFFF,
        lineHex = 0xFFD9E2EC,
        marginHex = 0xFFF09A9A,
        defaultInkHex = 0xFF111827
    ),
    GOODNOTES_CREAM(
        label = "Crema",
        backgroundHex = 0xFFFDFBF0,
        lineHex = 0xFFE5DEC4,
        marginHex = 0xFFE89B9B,
        defaultInkHex = 0xFF1F2937
    ),
    NIGHT_DARK(
        label = "Oscuro",
        backgroundHex = 0xFF1E1E24,
        lineHex = 0xFF343440,
        marginHex = 0xFF7B4A58,
        defaultInkHex = 0xFFF3F4F6
    )
}

@Serializable
enum class PageOrientation(
    val label: String,
    val widthUnits: Float,
    val heightUnits: Float
) {
    PORTRAIT("Vertical", 1000f, 1414f),
    LANDSCAPE("Horizontal", 1414f, 1000f)
}

@Serializable
enum class PaperSize(
    val labelEs: String,
    val subtitleEs: String,
    val portraitWidth: Float,
    val portraitHeight: Float,
    val isInfinite: Boolean = false
) {
    A4("A4", "210 × 297 mm · Estándar", 1000f, 1414f),
    LETTER("Carta", "216 × 279 mm · US Letter", 1000f, 1294f),
    LEGAL("Oficio", "216 × 356 mm · Largo", 1000f, 1647f),
    A3("A3", "297 × 420 mm · Gran formato", 1414f, 2000f),
    A5("A5", "148 × 210 mm · Compacto", 707f, 1000f),
    TABLET_16_10("Tablet 16:10", "Pantalla completa", 1000f, 1600f),
    SQUARE("Cuadrado", "1:1 · Mapas y esquemas", 1200f, 1200f),
    INFINITE_BOARD("Pizarra sin final", "Lienzo infinito sin bordes", 1600f, 1200f, isInfinite = true);

    fun dimensionsFor(orientation: PageOrientation): Pair<Float, Float> {
        if (isInfinite) return 1600f to 1200f
        if (this == SQUARE) return 1200f to 1200f
        val minDim = minOf(portraitWidth, portraitHeight)
        val maxDim = maxOf(portraitWidth, portraitHeight)
        return if (orientation == PageOrientation.PORTRAIT) minDim to maxDim else maxDim to minDim
    }
}

@Serializable
data class NotebookMeta(
    val id: String = newId(),
    val title: String,
    val folderId: String? = null,
    val isFavorite: Boolean = false,
    val isLocked: Boolean = false,
    val coverStyle: CoverStyle = CoverStyle.CLASSIC_NAVY,
    val defaultTemplate: PaperTemplate = PaperTemplate.RULED,
    val defaultTone: PaperTone = PaperTone.GOODNOTES_CREAM,
    val defaultPaperSize: PaperSize = PaperSize.A4,
    val orientation: PageOrientation = PageOrientation.PORTRAIT,
    val pageCount: Int = 1,
    val hasSourcePdf: Boolean = false,
    val sourcePdfName: String? = null,
    val driveFileId: String? = null,
    val drivePdfFileId: String? = null,
    val lastSyncedAt: Long? = null,
    val notionPageId: String? = null,
    val notionPageUrl: String? = null,
    val notionAutoSync: Boolean = false,
    val lastNotionSyncedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
data class LibraryIndex(
    val folders: List<FolderItem> = emptyList(),
    val notebooks: List<NotebookMeta> = emptyList()
)

@Serializable
enum class AppVisualStyle(
    val labelEs: String,
    val subtitleEs: String
) {
    GOODNOTES_CLASSIC("Clásico Zafiro", "Luminoso y cálido · estilo GoodNotes"),
    SAMSUNG_DARK("Estudio Grafito", "Oscuro moderno · estilo Samsung Notes"),
    PASTEL_SAGE("Pastel Académico", "Tonos salvia y lavanda sin fatiga visual"),
    OLED_MIDNIGHT("Noche OLED", "Negro profundo de alto contraste")
}

@Serializable
enum class PenTool(val label: String) {
    FOUNTAIN_PEN("Pluma"),
    BALLPOINT_PEN("Bolígrafo"),
    CALLIGRAPHY_PEN("Caligráfica"),
    BRUSH_PEN("Pincel"),
    PENCIL("Lápiz"),
    HIGHLIGHTER("Subrayador"),
    ERASER_STROKE("Borrador de trazo"),
    ERASER_AREA("Borrador por zona"),
    SHAPES("Formas"),
    LASSO("Lazo"),
    TEXT_BOX("Texto"),
    LASER_POINTER("Láser")
}

@Serializable
enum class ScribbleSensitivity(val labelEs: String, val descriptionEs: String) {
    LOW("Baja", "Estricta: solo borra con tachones claros, repetidos y encima de la tinta (recomendado)."),
    MEDIUM("Media", "Equilibrada: tachones de 5 pasadas sobre el trazo."),
    HIGH("Alta", "Detecta tachones cortos de 4 pasadas (puede confundirse con letras en zig-zag).")
}

@Serializable
enum class ShapeCategory(val labelEs: String) {
    BASIC("Básicas y Polígonos"),
    ARROWS("Flechas y Conectores"),
    CIRCUITS("Electrónica y Física"),
    DIAGRAMS("Diagramas y Mate")
}

@Serializable
enum class ShapeKind(
    val label: String,
    val category: ShapeCategory = ShapeCategory.BASIC
) {
    LINE("Línea", ShapeCategory.BASIC),
    RECTANGLE("Rectángulo", ShapeCategory.BASIC),
    ROUNDED_RECT("Rect. redondeado", ShapeCategory.BASIC),
    OVAL("Círculo / Elipse", ShapeCategory.BASIC),
    TRIANGLE("Triángulo", ShapeCategory.BASIC),
    RIGHT_TRIANGLE("Triángulo rectángulo", ShapeCategory.BASIC),
    DIAMOND("Rombo", ShapeCategory.BASIC),
    PARALLELOGRAM("Paralelogramo", ShapeCategory.BASIC),
    PENTAGON("Pentágono", ShapeCategory.BASIC),
    HEXAGON("Hexágono", ShapeCategory.BASIC),
    STAR("Estrella", ShapeCategory.BASIC),
    ARROW("Flecha simple", ShapeCategory.ARROWS),
    DOUBLE_ARROW("Flecha doble", ShapeCategory.ARROWS),
    BLOCK_ARROW("Flecha con relleno", ShapeCategory.ARROWS),
    RESISTOR("Resistencia (Ω)", ShapeCategory.CIRCUITS),
    CAPACITOR("Condensador", ShapeCategory.CIRCUITS),
    INDUCTOR("Bobina / Inductor", ShapeCategory.CIRCUITS),
    DIODE("Diodo", ShapeCategory.CIRCUITS),
    VOLTAGE_SOURCE("Fuente DC (+/-)", ShapeCategory.CIRCUITS),
    GROUND("Tierra (GND)", ShapeCategory.CIRCUITS),
    AXES_2D("Ejes X / Y", ShapeCategory.DIAGRAMS),
    SINE_WAVE("Onda senoidal", ShapeCategory.DIAGRAMS),
    CYLINDER("Cilindro", ShapeCategory.DIAGRAMS),
    CLOUD_CALLOUT("Bocadillo", ShapeCategory.DIAGRAMS);

    val isClosedFillable: Boolean
        get() = when (this) {
            RECTANGLE, ROUNDED_RECT, OVAL, TRIANGLE, RIGHT_TRIANGLE,
            DIAMOND, PARALLELOGRAM, PENTAGON, HEXAGON, STAR,
            BLOCK_ARROW, DIODE, VOLTAGE_SOURCE, CYLINDER, CLOUD_CALLOUT -> true
            LINE, ARROW, DOUBLE_ARROW, RESISTOR, CAPACITOR,
            INDUCTOR, GROUND, AXES_2D, SINE_WAVE -> false
        }

    val preferredFillAlpha: Float
        get() = when (this) {
            BLOCK_ARROW, DIODE -> 0.24f
            else -> 0.11f
        }
}

@Serializable
data class BrushPreset(
    val id: String = newId(),
    val tool: PenTool,
    val colorArgb: Long,
    val width: Float,
    val opacity: Float = 1.0f
)

@Serializable
data class StrokePoint(
    val x: Float,
    val y: Float,
    val pressure: Float = 0.5f,
    val tilt: Float = 0f,
    val timestampDeltaMs: Int = 0
)

@Serializable
data class InkStroke(
    val id: String = newId(),
    val tool: PenTool = PenTool.FOUNTAIN_PEN,
    val colorArgb: Long = 0xFF111827,
    val baseWidth: Float = 4.0f,
    val opacity: Float = 1.0f,
    val isHighlighter: Boolean = false,
    val points: List<StrokePoint> = emptyList()
)

@Serializable
data class ShapeElement(
    val id: String = newId(),
    val kind: ShapeKind,
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float,
    val midX: Float? = null,
    val midY: Float? = null,
    val colorArgb: Long = 0xFF1B4FD8,
    val strokeWidth: Float = 4.0f,
    val opacity: Float = 1.0f,
    val filled: Boolean = true,
    val fillAlpha: Float = 0.11f
)

@Serializable
data class TextBoxElement(
    val id: String = newId(),
    val x: Float,
    val y: Float,
    val width: Float = 420f,
    val text: String,
    val fontSizeSp: Float = 22f,
    val colorArgb: Long = 0xFF111827,
    val isAiSummary: Boolean = false
)

@Serializable
data class PhotoElement(
    val id: String = newId(),
    val assetFileName: String,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float = 0f,
    val caption: String = ""
)

@Serializable
data class NotePage(
    val id: String = newId(),
    val pageNumber: Int,
    val template: PaperTemplate = PaperTemplate.RULED,
    val tone: PaperTone = PaperTone.GOODNOTES_CREAM,
    val paperSize: PaperSize = PaperSize.A4,
    val isInfiniteBoard: Boolean = false,
    val width: Float = 1000f,
    val height: Float = 1414f,
    val pdfPageIndex: Int? = null,
    val strokes: List<InkStroke> = emptyList(),
    val shapes: List<ShapeElement> = emptyList(),
    val textBoxes: List<TextBoxElement> = emptyList(),
    val photos: List<PhotoElement> = emptyList()
)

@Serializable
data class NotebookBundleManifest(
    val formatVersion: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val meta: NotebookMeta,
    val pageIds: List<String>
)

data class UndoSnapshot(
    val strokes: List<InkStroke>,
    val shapes: List<ShapeElement>,
    val textBoxes: List<TextBoxElement>,
    val photos: List<PhotoElement>
) {
    companion object {
        fun from(page: NotePage) = UndoSnapshot(
            strokes = page.strokes,
            shapes = page.shapes,
            textBoxes = page.textBoxes,
            photos = page.photos
        )
    }

    fun applyTo(page: NotePage): NotePage = page.copy(
        strokes = strokes,
        shapes = shapes,
        textBoxes = textBoxes,
        photos = photos
    )
}
