package com.inknotes.tablet.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FolderSpecial
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.inknotes.tablet.drive.DriveRemoteFile
import com.inknotes.tablet.model.FolderHierarchy
import com.inknotes.tablet.model.FolderItem
import com.inknotes.tablet.model.NotebookMeta
import com.inknotes.tablet.notion.NotionTarget
import com.inknotes.tablet.ui.LibrarySection
import com.inknotes.tablet.ui.UiState
import com.inknotes.tablet.ui.dialogs.NotionLibraryPane
import com.inknotes.tablet.ui.theme.InkPrimary
import com.inknotes.tablet.ui.theme.InkSuccess
import com.inknotes.tablet.ui.theme.LocalInkPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: UiState,
    onSelectSection: (LibrarySection) -> Unit,
    onSelectFolder: (String?) -> Unit,
    onRequestOpenFolder: (FolderItem) -> Unit,
    onSearchChange: (String) -> Unit,
    onOpenNotebook: (NotebookMeta) -> Unit,
    onToggleFavorite: (NotebookMeta) -> Unit,
    onToggleNotebookLocked: (NotebookMeta) -> Unit,
    onDeleteNotebook: (String) -> Unit,
    onToggleFolderFavorite: (FolderItem) -> Unit,
    onToggleFolderLocked: (FolderItem) -> Unit,
    onExportFolderPdfZip: (FolderItem) -> Unit,
    onShareFolderPdfZip: (FolderItem) -> Unit,
    onDeleteFolder: (FolderItem) -> Unit,
    onRequestMoveFolder: (FolderItem) -> Unit,
    onRequestMoveNotebook: (NotebookMeta) -> Unit,
    onShowNewNotebookDialog: () -> Unit,
    onShowCreateFolderDialog: (parentFolderId: String?) -> Unit,
    onRequestImportPdf: () -> Unit,
    onRequestImportBundle: () -> Unit,
    onRequestLinkDriveFolder: () -> Unit,
    onOpenGoogleAccount: () -> Unit,
    onOpenStylePicker: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefreshDriveCloud: () -> Unit,
    onDownloadCloudFile: (DriveRemoteFile) -> Unit,
    onUpdateNotionConfig: (Boolean, String, Boolean) -> Unit,
    onStartNotionBrowserOAuth: (String, String) -> Unit,
    onStartNotionInAppOAuth: (String, String) -> Unit,
    onSaveNotionOAuthConfig: (String, String) -> Unit,
    onVerifyNotionAndLoadTargets: (String) -> Unit,
    onSelectNotionTarget: (NotionTarget) -> Unit,
    onDisconnectNotion: () -> Unit,
    onToggleNotebookNotionAutoSync: (NotebookMeta) -> Unit,
    onSyncNotebookToNotion: (NotebookMeta) -> Unit
) {
    var showNewMenu by remember { mutableStateOf(false) }

    val validFolderIds = remember(state.library.folders) {
        state.library.folders.map { it.id }.toSet()
    }
    val currentFolder = state.library.folders.firstOrNull { it.id == state.selectedFolderId }
    val breadcrumbs = remember(state.library.folders, state.selectedFolderId) {
        FolderHierarchy.buildBreadcrumbPath(state.library.folders, state.selectedFolderId)
    }

    BackHandler(enabled = currentFolder != null) {
        onSelectFolder(currentFolder?.parentFolderId)
    }

    val visibleFolders = remember(state.library.folders, state.selectedSection, state.selectedFolderId, state.searchQuery, validFolderIds) {
        val q = state.searchQuery.trim()
        when {
            state.selectedFolderId != null -> {
                if (q.isBlank()) {
                    state.library.folders.filter { it.parentFolderId == state.selectedFolderId }
                } else {
                    val subtree = FolderHierarchy.collectDescendantFolderIds(state.library.folders, state.selectedFolderId)
                    state.library.folders.filter {
                        it.id != state.selectedFolderId && it.id in subtree && it.name.contains(q, ignoreCase = true)
                    }
                }
            }
            state.selectedSection == LibrarySection.FAVORITE_FOLDERS -> state.library.folders.filter {
                it.isFavorite && (q.isBlank() || it.name.contains(q, ignoreCase = true))
            }
            state.selectedSection == LibrarySection.FAVORITES -> state.library.folders.filter {
                it.isFavorite && (q.isBlank() || it.name.contains(q, ignoreCase = true))
            }
            state.selectedSection == LibrarySection.ALL_DOCS -> {
                if (q.isBlank()) {
                    state.library.folders.filter { it.parentFolderId == null || it.parentFolderId !in validFolderIds }
                } else {
                    state.library.folders.filter { it.name.contains(q, ignoreCase = true) }
                }
            }
            else -> emptyList()
        }
    }

    val visibleNotebooks = remember(state.library.notebooks, state.library.folders, state.selectedSection, state.selectedFolderId, state.searchQuery, validFolderIds) {
        val q = state.searchQuery.trim()
        if (state.selectedSection == LibrarySection.FAVORITE_FOLDERS && state.selectedFolderId == null) {
            emptyList()
        } else if (state.selectedFolderId != null) {
            if (q.isBlank()) {
                state.library.notebooks.filter { it.folderId == state.selectedFolderId }
            } else {
                val subtree = FolderHierarchy.collectDescendantFolderIds(state.library.folders, state.selectedFolderId)
                state.library.notebooks.filter { it.folderId in subtree && it.title.contains(q, ignoreCase = true) }
            }
        } else {
            state.library.notebooks.filter { nb ->
                val matchesSection = when (state.selectedSection) {
                    LibrarySection.ALL_DOCS -> if (q.isBlank()) {
                        nb.folderId == null || nb.folderId !in validFolderIds
                    } else true
                    LibrarySection.FAVORITES -> nb.isFavorite
                    LibrarySection.FAVORITE_FOLDERS -> false
                    LibrarySection.GOOGLE_DRIVE -> true
                    LibrarySection.NOTION -> true
                }
                val matchesQuery = q.isBlank() || nb.title.contains(q, ignoreCase = true)
                matchesSection && matchesQuery
            }
        }
    }

    val palette = LocalInkPalette.current

    Row(modifier = Modifier.fillMaxSize().background(palette.libraryBg)) {
        // Tablet Navigation Rail (unified visual palette)
        NavigationRail(
            containerColor = palette.topChromeBg,
            header = {
                Box(
                    modifier = Modifier
                        .padding(top = 14.dp, bottom = 8.dp)
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.linearGradient(listOf(palette.primaryAccent, palette.secondaryAccent))
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.MenuBook,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        ) {
            Spacer(Modifier.height(10.dp))
            NavigationRailItem(
                selected = state.selectedSection == LibrarySection.ALL_DOCS,
                onClick = { onSelectSection(LibrarySection.ALL_DOCS) },
                icon = { Icon(Icons.Rounded.Description, contentDescription = "Documentos") },
                label = { Text("Notas") }
            )
            NavigationRailItem(
                selected = state.selectedSection == LibrarySection.FAVORITE_FOLDERS,
                onClick = { onSelectSection(LibrarySection.FAVORITE_FOLDERS) },
                icon = { Icon(Icons.Rounded.FolderSpecial, contentDescription = "Carpetas Favoritas") },
                label = { Text("Carp. Fav.") }
            )
            NavigationRailItem(
                selected = state.selectedSection == LibrarySection.FAVORITES,
                onClick = { onSelectSection(LibrarySection.FAVORITES) },
                icon = { Icon(Icons.Rounded.Star, contentDescription = "Favoritos") },
                label = { Text("Favoritos") }
            )
            NavigationRailItem(
                selected = state.selectedSection == LibrarySection.GOOGLE_DRIVE,
                onClick = { onSelectSection(LibrarySection.GOOGLE_DRIVE) },
                icon = { Icon(Icons.Rounded.Cloud, contentDescription = "Google Drive") },
                label = { Text("Drive") }
            )
            NavigationRailItem(
                selected = state.selectedSection == LibrarySection.NOTION,
                onClick = { onSelectSection(LibrarySection.NOTION) },
                icon = { Icon(Icons.Rounded.AutoStories, contentDescription = "Notion") },
                label = { Text("Notion") }
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onOpenStylePicker) {
                Icon(
                    Icons.Rounded.Palette,
                    contentDescription = "Estilo visual",
                    tint = palette.primaryAccent
                )
            }
            IconButton(onClick = onOpenGoogleAccount) {
                Icon(
                    Icons.Rounded.AccountCircle,
                    contentDescription = "Cuenta Google",
                    tint = if (state.settings.isGoogleSignedIn) InkSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onOpenSecurity) {
                Icon(
                    Icons.Rounded.Security,
                    contentDescription = "Seguridad y PIN",
                    tint = if (state.settings.appLockEnabled) palette.primaryAccent else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onOpenSettings, modifier = Modifier.padding(bottom = 12.dp)) {
                Icon(Icons.Rounded.Settings, contentDescription = "Ajustes IA y Drive")
            }
        }

        Scaffold(
            containerColor = palette.libraryBg,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = palette.libraryBg),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val titleText = when {
                                currentFolder != null -> currentFolder.name
                                state.selectedSection == LibrarySection.FAVORITE_FOLDERS -> "Carpetas Favoritas"
                                state.selectedSection == LibrarySection.FAVORITES -> "Favoritos"
                                state.selectedSection == LibrarySection.GOOGLE_DRIVE -> "Google Drive"
                                state.selectedSection == LibrarySection.NOTION -> "Notion (Opcional)"
                                else -> "Mis Cuadernos"
                            }
                            if (currentFolder != null) {
                                IconButton(onClick = { onSelectFolder(currentFolder.parentFolderId) }) {
                                    Icon(Icons.Rounded.FolderOpen, contentDescription = "Subir un nivel", tint = InkPrimary)
                                }
                            }
                            Text(titleText, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                        }
                    },
                    actions = {
                        if (currentFolder != null) {
                            OutlinedButton(
                                onClick = { onExportFolderPdfZip(currentFolder) },
                                modifier = Modifier.padding(end = 8.dp)
                            ) {
                                Icon(Icons.Rounded.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Exportar ZIP (PDFs)")
                            }
                        }
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = onSearchChange,
                            placeholder = { Text("Buscar cuadernos o carpetas…") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier
                                .width(260.dp)
                                .padding(end = 12.dp)
                        )
                        Box {
                            FloatingActionButton(
                                onClick = { showNewMenu = true },
                                containerColor = InkPrimary,
                                contentColor = Color.White,
                                modifier = Modifier.padding(end = 16.dp).height(44.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Nuevo", fontWeight = FontWeight.SemiBold)
                                }
                            }
                            DropdownMenu(expanded = showNewMenu, onDismissRequest = { showNewMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Nuevo Cuaderno") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null) },
                                    onClick = { showNewMenu = false; onShowNewNotebookDialog() }
                                )
                                DropdownMenuItem(
                                    text = { Text("Importar PDF") },
                                    leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null) },
                                    onClick = { showNewMenu = false; onRequestImportPdf() }
                                )
                                DropdownMenuItem(
                                    text = { Text(if (currentFolder != null) "Nueva Subcarpeta" else "Nueva Carpeta") },
                                    leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                                    onClick = { showNewMenu = false; onShowCreateFolderDialog(currentFolder?.id) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Importar respaldo (.inknotes.zip)") },
                                    leadingIcon = { Icon(Icons.Rounded.UploadFile, contentDescription = null) },
                                    onClick = { showNewMenu = false; onRequestImportBundle() }
                                )
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            if (state.isLoading) {
                Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = InkPrimary)
                }
            } else if (state.selectedSection == LibrarySection.GOOGLE_DRIVE) {
                GoogleDriveLibraryPane(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    state = state,
                    onLinkFolder = onRequestLinkDriveFolder,
                    onOpenGoogleAccount = onOpenGoogleAccount,
                    onOpenSettings = onOpenSettings,
                    onRefreshCloud = onRefreshDriveCloud,
                    onDownloadFile = onDownloadCloudFile
                )
            } else if (state.selectedSection == LibrarySection.NOTION) {
                NotionLibraryPane(
                    modifier = Modifier.fillMaxSize().padding(innerPadding),
                    state = state,
                    onUpdateNotionConfig = onUpdateNotionConfig,
                    onStartNotionBrowserOAuth = onStartNotionBrowserOAuth,
                    onStartNotionInAppOAuth = onStartNotionInAppOAuth,
                    onSaveNotionOAuthConfig = onSaveNotionOAuthConfig,
                    onVerifyAndLoadTargets = onVerifyNotionAndLoadTargets,
                    onSelectTarget = onSelectNotionTarget,
                    onDisconnectNotion = onDisconnectNotion,
                    onToggleNotebookAutoSync = onToggleNotebookNotionAutoSync,
                    onSyncNotebookNow = onSyncNotebookToNotion
                )
            } else {
                Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    if (currentFolder != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = palette.topChromeBg,
                                modifier = Modifier.clickable { onSelectFolder(null) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Rounded.Home, contentDescription = "Inicio", tint = InkPrimary, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Inicio", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                }
                            }
                            breadcrumbs.forEachIndexed { idx, crumb ->
                                Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                                val isCurrent = idx == breadcrumbs.lastIndex
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isCurrent) InkPrimary.copy(alpha = 0.14f) else palette.topChromeBg,
                                    modifier = Modifier.clickable(enabled = !isCurrent) { onSelectFolder(crumb.id) }
                                ) {
                                    Text(
                                        crumb.name,
                                        fontSize = 12.sp,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isCurrent) InkPrimary else palette.textPrimary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            TextButton(onClick = { onShowCreateFolderDialog(currentFolder.id) }) {
                                Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Nueva subcarpeta", fontSize = 12.sp)
                            }
                        }
                    }
                    if (visibleFolders.isEmpty() && visibleNotebooks.isEmpty()) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    if (state.selectedSection == LibrarySection.FAVORITE_FOLDERS) Icons.Rounded.FolderSpecial else Icons.Rounded.Description,
                                    contentDescription = null,
                                    tint = Color(0xFF94A3B8),
                                    modifier = Modifier.size(64.dp)
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    when {
                                        currentFolder != null -> "Esta carpeta está vacía.\nPulsa \"Nueva subcarpeta\" o \"+ Nuevo\" para crear contenido."
                                        state.selectedSection == LibrarySection.FAVORITE_FOLDERS ->
                                            "Aún no tienes carpetas favoritas.\nPulsa la estrella en cualquier carpeta para fijarla aquí."
                                        else -> "No se encontraron cuadernos ni carpetas."
                                    },
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 185.dp),
                            contentPadding = PaddingValues(20.dp),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalArrangement = Arrangement.spacedBy(24.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(visibleFolders, key = { "folder_${it.id}" }) { folder ->
                                val (subCount, nbCount) = FolderHierarchy.countFolderContents(
                                    state.library.folders,
                                    state.library.notebooks,
                                    folder.id
                                )
                                val parentPath = if (state.selectedFolderId == null && folder.parentFolderId != null) {
                                    FolderHierarchy.formatParentPath(state.library.folders, folder)
                                } else ""
                                FolderCard(
                                    folder = folder,
                                    subfolderCount = subCount,
                                    notebookCount = nbCount,
                                    parentPathLabel = parentPath,
                                    onClick = { onRequestOpenFolder(folder) },
                                    onToggleFavorite = { onToggleFolderFavorite(folder) },
                                    onToggleLocked = { onToggleFolderLocked(folder) },
                                    onCreateSubfolderHere = { onShowCreateFolderDialog(folder.id) },
                                    onRequestMoveFolder = { onRequestMoveFolder(folder) },
                                    onExportPdfZip = { onExportFolderPdfZip(folder) },
                                    onSharePdfZip = { onShareFolderPdfZip(folder) },
                                    onDelete = { onDeleteFolder(folder) }
                                )
                            }
                            items(visibleNotebooks, key = { "nb_${it.id}" }) { nb ->
                                NotebookCoverCard(
                                    meta = nb,
                                    onClick = { onOpenNotebook(nb) },
                                    onToggleFavorite = { onToggleFavorite(nb) },
                                    onToggleLocked = { onToggleNotebookLocked(nb) },
                                    onRequestMoveNotebook = { onRequestMoveNotebook(nb) },
                                    onDelete = { onDeleteNotebook(nb.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderCard(
    folder: FolderItem,
    subfolderCount: Int,
    notebookCount: Int,
    parentPathLabel: String,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleLocked: () -> Unit,
    onCreateSubfolderHere: () -> Unit,
    onRequestMoveFolder: () -> Unit,
    onExportPdfZip: () -> Unit,
    onSharePdfZip: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.88f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(folder.colorHex).copy(alpha = 0.14f))
                .border(1.dp, Color(folder.colorHex).copy(alpha = 0.35f), RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Folder,
                contentDescription = null,
                tint = Color(folder.colorHex),
                modifier = Modifier.size(84.dp)
            )
            if (folder.isLocked) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF0F172A).copy(alpha = 0.85f),
                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                ) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = "Carpeta bloqueada",
                        tint = Color.White,
                        modifier = Modifier.padding(6.dp).size(15.dp)
                    )
                }
            }
            Row(modifier = Modifier.align(Alignment.TopEnd).padding(2.dp)) {
                IconButton(onClick = onToggleFavorite, modifier = Modifier.size(34.dp)) {
                    Icon(
                        if (folder.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = "Carpeta favorita",
                        tint = if (folder.isFavorite) Color(0xFFF59E0B) else Color(0xFF475569),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "Opciones", tint = Color(0xFF334155))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Crear subcarpeta aquí") },
                            leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null) },
                            onClick = { menuOpen = false; onCreateSubfolderHere() }
                        )
                        DropdownMenuItem(
                            text = { Text("Mover a carpeta…") },
                            leadingIcon = { Icon(Icons.Rounded.DriveFileMove, contentDescription = null) },
                            onClick = { menuOpen = false; onRequestMoveFolder() }
                        )
                        DropdownMenuItem(
                            text = { Text(if (folder.isFavorite) "Quitar de Carpetas Fav." else "Añadir a Carpetas Fav.") },
                            leadingIcon = { Icon(Icons.Rounded.Star, contentDescription = null) },
                            onClick = { menuOpen = false; onToggleFavorite() }
                        )
                        DropdownMenuItem(
                            text = { Text("Exportar ZIP (todos los PDFs)") },
                            leadingIcon = { Icon(Icons.Rounded.FolderZip, contentDescription = null) },
                            onClick = { menuOpen = false; onExportPdfZip() }
                        )
                        DropdownMenuItem(
                            text = { Text("Compartir ZIP de PDFs") },
                            leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                            onClick = { menuOpen = false; onSharePdfZip() }
                        )
                        DropdownMenuItem(
                            text = { Text(if (folder.isLocked) "Desbloquear carpeta" else "Bloquear con PIN/Huella") },
                            leadingIcon = {
                                Icon(
                                    if (folder.isLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                                    contentDescription = null
                                )
                            },
                            onClick = { menuOpen = false; onToggleLocked() }
                        )
                        DropdownMenuItem(
                            text = { Text("Eliminar carpeta") },
                            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(folder.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val countText = if (subfolderCount > 0) {
            "$subfolderCount subcarpeta(s) · $notebookCount cuaderno(s)"
        } else {
            "$notebookCount cuaderno(s)"
        }
        Text(countText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (parentPathLabel.isNotBlank()) {
            Text(parentPathLabel, fontSize = 10.sp, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun NotebookCoverCard(
    meta: NotebookMeta,
    onClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onToggleLocked: () -> Unit,
    onRequestMoveNotebook: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val primary = Color(meta.coverStyle.primaryHex)
    val spine = Color(meta.coverStyle.spineHex)
    val accent = Color(meta.coverStyle.accentHex)
    val titleColor = if (meta.coverStyle.isDarkText) Color(0xFF271C12) else Color.White

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.76f)
                .shadow(elevation = 8.dp, shape = RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp, topStart = 6.dp, bottomStart = 6.dp))
                .clip(RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp, topStart = 6.dp, bottomStart = 6.dp))
                .background(primary)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(20.dp)
                    .background(spine)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 34.dp, end = 16.dp, top = 46.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = if (meta.coverStyle.isDarkText) 0.55f else 0.16f))
                    .padding(12.dp)
            ) {
                Text(
                    text = meta.title,
                    color = titleColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.align(Alignment.BottomStart).padding(start = 32.dp, bottom = 14.dp)
            ) {
                if (meta.hasSourcePdf) {
                    Surface(color = accent.copy(alpha = 0.92f), shape = RoundedCornerShape(6.dp)) {
                        Text(
                            "PDF",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF0F172A),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (meta.isLocked) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = "Cuaderno bloqueado",
                        tint = titleColor.copy(alpha = 0.9f),
                        modifier = Modifier.size(16.dp)
                    )
                }
                if (meta.lastSyncedAt != null) {
                    Icon(
                        Icons.Rounded.CloudDone,
                        contentDescription = "Sincronizado en Drive",
                        tint = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Row(modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)) {
                IconButton(onClick = onToggleFavorite, modifier = Modifier.size(34.dp)) {
                    Icon(
                        if (meta.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = "Favorito",
                        tint = if (meta.isFavorite) Color(0xFFFBBF24) else titleColor.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "Más", tint = titleColor.copy(alpha = 0.9f), modifier = Modifier.size(20.dp))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Abrir") },
                            onClick = { menuOpen = false; onClick() }
                        )
                        DropdownMenuItem(
                            text = { Text("Mover a carpeta…") },
                            leadingIcon = { Icon(Icons.Rounded.DriveFileMove, contentDescription = null) },
                            onClick = { menuOpen = false; onRequestMoveNotebook() }
                        )
                        DropdownMenuItem(
                            text = { Text(if (meta.isLocked) "Quitar bloqueo" else "Bloquear con PIN/Huella") },
                            leadingIcon = {
                                Icon(
                                    if (meta.isLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                                    contentDescription = null
                                )
                            },
                            onClick = { menuOpen = false; onToggleLocked() }
                        )
                        DropdownMenuItem(
                            text = { Text("Eliminar cuaderno") },
                            leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(meta.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            "${meta.pageCount} pág. · ${meta.defaultTemplate.label}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun GoogleDriveLibraryPane(
    modifier: Modifier,
    state: UiState,
    onLinkFolder: () -> Unit,
    onOpenGoogleAccount: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefreshCloud: () -> Unit,
    onDownloadFile: (DriveRemoteFile) -> Unit
) {
    Column(
        modifier = modifier.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(20.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("1. Carpeta Directa de Google Drive (Sin Claves)", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Spacer(Modifier.height(4.dp))
                    val desc = if (state.settings.driveLinkedFolderName.isNotBlank()) {
                        "Vinculada: ${state.settings.driveLinkedFolderName}"
                    } else {
                        "Selecciona una carpeta en la app Google Drive de tu tablet para guardar copias (.inknotes.zip y PDF) con 1 toque."
                    }
                    Text(desc, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(16.dp))
                OutlinedButton(onClick = onLinkFolder) {
                    Text(if (state.settings.driveLinkedFolderUri.isNotBlank()) "Cambiar carpeta" else "Vincular carpeta")
                }
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().weight(1f)
        ) {
            Column(modifier = Modifier.padding(20.dp).fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("2. Sincronización en la Nube (Google Drive API v3)", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        val cloudReady = state.settings.hasDriveCloudOAuth
                        Text(
                            when {
                                cloudReady && state.settings.isGoogleSignedIn ->
                                    "OAuth nube activo (${state.settings.googleAccountEmail}) · Carpeta: \"InkNotes Cuadernos\""
                                cloudReady ->
                                    "Token OAuth configurado · Carpeta: \"InkNotes Cuadernos\""
                                state.settings.isGoogleSignedIn ->
                                    "Cuenta vinculada (${state.settings.googleAccountEmail}). Usa la Carpeta Directa arriba o activa OAuth 2.0 PKCE en Cuenta."
                                else ->
                                    "Inicia sesión con tu cuenta Google o vincula una carpeta directa de Drive arriba."
                            },
                            color = if (cloudReady) InkSuccess else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onOpenGoogleAccount) {
                            Icon(Icons.Rounded.AccountCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (state.settings.isGoogleSignedIn) "Cuenta" else "Iniciar sesión")
                        }
                        OutlinedButton(onClick = onOpenSettings) { Text("Ajustes") }
                        OutlinedButton(onClick = onRefreshCloud, enabled = !state.isSyncingDrive) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Actualizar")
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (state.isSyncingDrive) {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (state.driveFiles.isEmpty()) {
                    Text(
                        state.driveStatusMessage ?: "Pulsa \"Actualizar\" después de configurar tu token OAuth.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.driveFiles.forEach { file ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier.size(36.dp).clip(CircleShape).background(InkPrimary.copy(alpha = 0.12f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Rounded.Cloud, contentDescription = null, tint = InkPrimary, modifier = Modifier.size(20.dp))
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(file.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${file.sizeBytes / 1024} KB · ${file.modifiedTime.take(10)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (file.name.endsWith(".inknotes.zip", ignoreCase = true)) {
                                        OutlinedButton(onClick = { onDownloadFile(file) }) {
                                            Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Importar")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
