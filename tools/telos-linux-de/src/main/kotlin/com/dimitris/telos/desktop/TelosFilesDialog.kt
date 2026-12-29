package com.dimitris.telos.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private val FmBg = Color(0xFF1C1C1C)
private val FmSidebar = Color(0xFF222222)
private val FmCard = Color(0xFF2B2B2B)
private val FmBorder = Color(0xFF3A3A3A)
private val FmText = Color(0xFFF3F3F3)
private val FmMuted = Color(0xFFACACAC)

private enum class SortField(val label: String) {
    NAME("Name"),
    SIZE("Size"),
    MODIFIED("Modified"),
    TYPE("Type"),
}

private data class PaneState(
    val id: Int,
    val title: String,
    val currentDir: File,
    val backStack: List<File> = emptyList(),
    val forwardStack: List<File> = emptyList(),
    val selectedPaths: Set<String> = emptySet(),
    val filterQuery: String = "",
    val editingPath: Boolean = false,
    val pathDraft: String = currentDir.absolutePath,
)

private data class FileClipboard(
    val paths: List<String>,
    val isCut: Boolean,
)

private data class EntryMeta(
    val file: File,
    val isDir: Boolean,
    val sizeBytes: Long,
    val modifiedMs: Long,
    val ext: String,
)

private val TEXT_EXTS = setOf(
    "txt", "md", "json", "jsonc", "yaml", "yml", "xml", "toml", "ini", "properties",
    "conf", "cfg", "sh", "bash", "kt", "kts", "java", "py", "ts", "tsx", "js", "jsx",
    "css", "html", "sql", "csv", "log", "gradle", "cs", "rs", "c", "h", "cpp",
)

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024) return "%.1f MB".format(mb)
    return "%.2f GB".format(mb / 1024.0)
}

private val FILE_DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
private val TRASH_STAMP_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")

private fun sanitizeEntryName(raw: String): String? {
    val clean = raw.trim().replace("/", "").replace("\u0000", "")
    if (clean.isEmpty() || clean == "." || clean == "..") return null
    return clean
}

private fun isSameOrDescendant(src: Path, dst: Path): Boolean {
    val s = src.toAbsolutePath().normalize()
    val d = dst.toAbsolutePath().normalize()
    return d == s || d.startsWith(s)
}

private fun formatDate(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(FILE_DATE_FORMATTER)

private fun trashFilesDir(): File {
    val f = File(System.getProperty("user.home"), ".local/share/Trash/files")
    f.mkdirs()
    return f
}

private fun trashInfoDir(): File {
    val f = File(System.getProperty("user.home"), ".local/share/Trash/info")
    f.mkdirs()
    return f
}

private fun discoverMountedDrives(): List<File> {
    val user = System.getProperty("user.name").orEmpty()
    val candidates = listOf(
        File("/media", user),
        File("/run/media", user),
        File("/mnt"),
    )
    val found = mutableListOf<File>()
    for (base in candidates) {
        if (base.isDirectory) {
            base.listFiles()?.filter { it.isDirectory }?.forEach { found.add(it) }
        }
    }
    return found.distinctBy { it.absolutePath }
}

private fun uniqueTargetFile(dir: File, name: String): File {
    val direct = File(dir, name)
    if (!direct.exists()) return direct
    val dot = name.lastIndexOf('.')
    val stem = if (dot > 0) name.substring(0, dot) else name
    val ext = if (dot > 0) name.substring(dot) else ""
    var n = 1
    while (true) {
        val candidate = File(dir, "$stem ($n)$ext")
        if (!candidate.exists()) return candidate
        n++
    }
}

private fun copyRecursivelySafe(src: Path, dst: Path) {
    if (Files.isDirectory(src)) {
        Files.createDirectories(dst)
        Files.list(src).use { stream ->
            stream.forEach { child ->
                copyRecursivelySafe(child, dst.resolve(child.fileName))
            }
        }
    } else {
        Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES)
    }
}

private fun moveToTrash(file: File): Boolean {
    return try {
        val dest = uniqueTargetFile(trashFilesDir(), file.name)
        val stamp = LocalDateTime.now().format(TRASH_STAMP_FORMATTER)
        val info = File(trashInfoDir(), "${dest.name}.trashinfo")
        val encodedPath = file.absolutePath.split('/').joinToString("/") { seg ->
            if (seg.isEmpty()) "" else URLEncoder.encode(seg, StandardCharsets.UTF_8).replace("+", "%20")
        }
        info.writeText("[Trash Info]\nPath=$encodedPath\nDeletionDate=$stamp\n")
        try {
            Files.move(file.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) {
            copyRecursivelySafe(file.toPath(), dest.toPath())
            file.deleteRecursively()
        }
        true
    } catch (_: Exception) {
        false
    }
}

private fun restoreFromTrash(file: File): String {
    val info = File(trashInfoDir(), "${file.name}.trashinfo")
    val rawPath = if (info.exists()) {
        info.readLines().firstOrNull { it.startsWith("Path=") }?.removePrefix("Path=")?.trim()
    } else null
    val originalPath = rawPath?.let {
        try { URLDecoder.decode(it.replace("+", "%2B"), StandardCharsets.UTF_8) } catch (_: Exception) { it }
    }
    val target = if (!originalPath.isNullOrBlank()) {
        val orig = File(originalPath)
        orig.parentFile?.mkdirs()
        uniqueTargetFile(orig.parentFile ?: File(System.getProperty("user.home")), orig.name)
    } else {
        uniqueTargetFile(File(System.getProperty("user.home")), file.name)
    }
    return try {
        Files.move(file.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        if (info.exists()) info.delete()
        "Restored to ${target.absolutePath}"
    } catch (e: Exception) {
        "Restore failed: ${e.message}"
    }
}

private fun createZipArchive(sources: List<File>, outZip: File): String {
    return try {
        val outNorm = outZip.toPath().toAbsolutePath().normalize()
        ZipOutputStream(FileOutputStream(outZip)).use { zos ->
            for (src in sources) {
                val baseParent = src.parentFile?.toPath() ?: continue
                if (src.isDirectory) {
                    Files.walk(src.toPath()).use { stream ->
                        stream.forEach { p ->
                            if (!Files.isDirectory(p) && p.toAbsolutePath().normalize() != outNorm) {
                                val rel = baseParent.relativize(p).toString().replace('\\', '/')
                                zos.putNextEntry(ZipEntry(rel))
                                Files.copy(p, zos)
                                zos.closeEntry()
                            }
                        }
                    }
                } else if (src.toPath().toAbsolutePath().normalize() != outNorm) {
                    zos.putNextEntry(ZipEntry(src.name))
                    Files.copy(src.toPath(), zos)
                    zos.closeEntry()
                }
            }
        }
        "Created ${outZip.name}"
    } catch (e: Exception) {
        "Compress failed: ${e.message}"
    }
}

private fun extractZipArchiveSafe(zipFile: File, destDir: File): String {
    return try {
        val rootCanonical = destDir.canonicalFile.toPath()
        destDir.mkdirs()
        ZipInputStream(zipFile.inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val outFile = File(destDir, entry.name).canonicalFile
                if (!outFile.toPath().startsWith(rootCanonical)) {
                    throw SecurityException("Blocked unsafe zip entry: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { zis.copyTo(it) }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        "Extracted into ${destDir.name}"
    } catch (e: Exception) {
        "Extract failed: ${e.message}"
    }
}

private fun folderSizeBytes(file: File, limitFiles: Int = 2500): Long {
    if (!file.isDirectory) return file.length()
    var sum = 0L
    var count = 0
    try {
        file.walkTopDown().forEach {
            if (it.isFile) {
                sum += it.length()
                count++
                if (count >= limitFiles) return sum
            }
        }
    } catch (_: Exception) {
        // Ignore unreadable dirs
    }
    return sum
}

private fun openTerminalIn(dir: File) {
    val terminals = listOf("foot", "kitty", "alacritty", "konsole", "gnome-terminal", "xfce4-terminal", "xterm")
    for (t in terminals) {
        if (SystemControls.hasCommand(t)) {
            val cmd = when (t) {
                "gnome-terminal" -> listOf(t, "--working-directory=${dir.absolutePath}")
                "konsole" -> listOf(t, "--workdir", dir.absolutePath)
                "xfce4-terminal" -> listOf(t, "--working-directory=${dir.absolutePath}")
                "foot" -> listOf(t, "--working-directory=${dir.absolutePath}")
                "kitty" -> listOf(t, "--directory", dir.absolutePath)
                "alacritty" -> listOf(t, "--working-directory", dir.absolutePath)
                else -> listOf(t)
            }
            try {
                ProcessBuilder(cmd).directory(dir).start()
                return
            } catch (_: Exception) {
                // Try next terminal
            }
        }
    }
}

private fun readPosixPerms(file: File): String {
    return try {
        PosixFilePermissions.toString(Files.getPosixFilePermissions(file.toPath()))
    } catch (_: Exception) {
        buildString {
            append(if (file.canRead()) 'r' else '-')
            append(if (file.canWrite()) 'w' else '-')
            append(if (file.canExecute()) 'x' else '-')
        }
    }
}

@Composable
fun TelosFilesDialog(
    config: TelosDesktopConfig,
    accentSoft: Color,
    onUpdateConfig: (TelosDesktopConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val home = remember { File(System.getProperty("user.home")) }
    val trashDir = remember { trashFilesDir() }

    var nextPaneId by remember { mutableStateOf(2) }
    var tabs by remember { mutableStateOf(listOf(PaneState(1, "Home", home))) }
    var activeTabIndex by remember { mutableStateOf(0) }
    var splitEnabled by remember { mutableStateOf(false) }
    var rightPane by remember { mutableStateOf(PaneState(999, "Downloads", File(home, "Downloads").takeIf { it.isDirectory } ?: home)) }
    var rightPaneFocused by remember { mutableStateOf(false) }

    var showInfoPanel by remember { mutableStateOf(true) }
    var sortField by remember { mutableStateOf(SortField.NAME) }
    var sortAsc by remember { mutableStateOf(true) }
    var clipboard by remember { mutableStateOf<FileClipboard?>(null) }
    var statusText by remember { mutableStateOf("") }
    var refreshTick by remember { mutableStateOf(0) }

    var showNewDialog by remember { mutableStateOf<String?>(null) } // "folder" | "file"
    var newNameDraft by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<File?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var deleteConfirmTargets by remember { mutableStateOf<List<File>?>(null) }
    var propertiesTarget by remember { mutableStateOf<File?>(null) }

    val mountedDrives by produceState(initialValue = emptyList<File>(), refreshTick) {
        value = withContext(Dispatchers.IO) { discoverMountedDrives() }
    }

    val leftPane = tabs.getOrElse(activeTabIndex) { tabs.first() }
    val activePane = if (splitEnabled && rightPaneFocused) rightPane else leftPane
    val inactivePane = if (splitEnabled) (if (rightPaneFocused) leftPane else rightPane) else null

    fun updateActivePane(transform: (PaneState) -> PaneState) {
        if (splitEnabled && rightPaneFocused) {
            rightPane = transform(rightPane)
        } else {
            val idx = activeTabIndex.coerceIn(0, tabs.lastIndex)
            tabs = tabs.toMutableList().apply { set(idx, transform(get(idx))) }
        }
    }

    fun navigateTo(dir: File, inRight: Boolean = (splitEnabled && rightPaneFocused)) {
        if (!dir.exists() || !dir.isDirectory) {
            statusText = "Folder not found: ${dir.path}"
            return
        }
        val title = if (dir.absolutePath == trashDir.absolutePath) "Trash" else dir.name.ifBlank { "/" }
        if (inRight) {
            rightPane = rightPane.copy(
                title = title,
                currentDir = dir,
                backStack = (rightPane.backStack + rightPane.currentDir).takeLast(40),
                forwardStack = emptyList(),
                selectedPaths = emptySet(),
                editingPath = false,
                pathDraft = dir.absolutePath,
            )
        } else {
            val idx = activeTabIndex.coerceIn(0, tabs.lastIndex)
            val cur = tabs[idx]
            tabs = tabs.toMutableList().apply {
                set(
                    idx,
                    cur.copy(
                        title = title,
                        currentDir = dir,
                        backStack = (cur.backStack + cur.currentDir).takeLast(40),
                        forwardStack = emptyList(),
                        selectedPaths = emptySet(),
                        editingPath = false,
                        pathDraft = dir.absolutePath,
                    )
                )
            }
        }
    }

    fun selectedFilesOf(pane: PaneState): List<File> =
        pane.selectedPaths.map { File(it) }.filter { it.exists() }

    fun pasteInto(targetDir: File, overrideClip: FileClipboard? = clipboard, forceMove: Boolean? = null) {
        val clip = overrideClip ?: return
        val isMove = forceMove ?: clip.isCut
        scope.launch {
            val count = withContext(Dispatchers.IO) {
                var done = 0
                for (p in clip.paths) {
                    val src = File(p)
                    if (!src.exists()) continue
                    if (src.isDirectory && isSameOrDescendant(src.toPath(), targetDir.toPath())) {
                        continue
                    }
                    val dst = uniqueTargetFile(targetDir, src.name)
                    try {
                        if (isMove) {
                            try {
                                Files.move(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
                            } catch (_: Exception) {
                                copyRecursivelySafe(src.toPath(), dst.toPath())
                                src.deleteRecursively()
                            }
                        } else {
                            copyRecursivelySafe(src.toPath(), dst.toPath())
                        }
                        done++
                    } catch (_: Exception) {
                        // Continue remaining items
                    }
                }
                done
            }
            if (isMove && overrideClip == null) clipboard = null
            statusText = "${if (isMove) "Moved" else "Copied"} $count item(s) to ${targetDir.name.ifBlank { "/" }}"
            refreshTick++
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            color = FmBg,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .fillMaxHeight(0.90f)
                .border(1.dp, FmBorder, RoundedCornerShape(14.dp)),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header / Tabs Bar
                Row(
                    modifier = Modifier.fillMaxWidth().background(FmSidebar).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, tint = accentSoft, modifier = Modifier.size(19.dp))
                        Text("Telos Files", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = FmText)
                        Spacer(Modifier.width(10.dp))
                        tabs.forEachIndexed { idx, t ->
                            val selected = idx == activeTabIndex
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) FmCard else Color.Transparent)
                                    .border(1.dp, if (selected) accentSoft.copy(alpha = 0.6f) else Color.Transparent, RoundedCornerShape(8.dp))
                                    .clickable { activeTabIndex = idx; rightPaneFocused = false }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Text(t.title, fontSize = 12.sp, color = if (selected) FmText else FmMuted, maxLines = 1)
                                if (tabs.size > 1) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Close tab",
                                        tint = FmMuted,
                                        modifier = Modifier.size(13.dp).clickable {
                                            val updated = tabs.toMutableList().apply { removeAt(idx) }
                                            tabs = updated
                                            activeTabIndex = activeTabIndex.coerceAtMost(updated.lastIndex)
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = {
                                val next = PaneState(nextPaneId++, activePane.title, activePane.currentDir)
                                tabs = tabs + next
                                activeTabIndex = tabs.lastIndex
                                rightPaneFocused = false
                            },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = "New tab", tint = FmMuted, modifier = Modifier.size(16.dp))
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { splitEnabled = !splitEnabled }) {
                            Icon(Icons.Rounded.ViewColumn, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (splitEnabled) accentSoft else FmMuted)
                            Spacer(Modifier.width(4.dp))
                            Text("Split", fontSize = 11.5.sp, color = if (splitEnabled) accentSoft else FmText)
                        }
                        TextButton(onClick = { showInfoPanel = !showInfoPanel }) {
                            Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (showInfoPanel) accentSoft else FmMuted)
                            Spacer(Modifier.width(4.dp))
                            Text("Info", fontSize = 11.5.sp, color = if (showInfoPanel) accentSoft else FmText)
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = FmMuted)
                        }
                    }
                }

                // Dolphin Action Toolbar
                Row(
                    modifier = Modifier.fillMaxWidth().background(Color(0xFF202020)).padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    ToolbarIcon(Icons.Rounded.ArrowBack, "Back", activePane.backStack.isNotEmpty()) {
                        val prev = activePane.backStack.lastOrNull() ?: return@ToolbarIcon
                        updateActivePane {
                            it.copy(
                                currentDir = prev,
                                title = prev.name.ifBlank { "/" },
                                backStack = it.backStack.dropLast(1),
                                forwardStack = (listOf(it.currentDir) + it.forwardStack).take(40),
                                selectedPaths = emptySet(),
                                pathDraft = prev.absolutePath,
                            )
                        }
                    }
                    ToolbarIcon(Icons.Rounded.ArrowForward, "Forward", activePane.forwardStack.isNotEmpty()) {
                        val nxt = activePane.forwardStack.firstOrNull() ?: return@ToolbarIcon
                        updateActivePane {
                            it.copy(
                                currentDir = nxt,
                                title = nxt.name.ifBlank { "/" },
                                backStack = (it.backStack + it.currentDir).takeLast(40),
                                forwardStack = it.forwardStack.drop(1),
                                selectedPaths = emptySet(),
                                pathDraft = nxt.absolutePath,
                            )
                        }
                    }
                    ToolbarIcon(Icons.Rounded.ArrowUpward, "Up", activePane.currentDir.parentFile != null) {
                        activePane.currentDir.parentFile?.let { navigateTo(it) }
                    }
                    ToolbarIcon(Icons.Rounded.Refresh, "Refresh", true) { refreshTick++ }

                    // Editable Breadcrumb / Path bar
                    if (activePane.editingPath) {
                        OutlinedTextField(
                            value = activePane.pathDraft,
                            onValueChange = { v -> updateActivePane { it.copy(pathDraft = v) } },
                            singleLine = true,
                            trailingIcon = {
                                IconButton(onClick = {
                                    val expanded = activePane.pathDraft.replaceFirst("~", home.absolutePath)
                                    navigateTo(File(expanded))
                                }) { Icon(Icons.Rounded.ArrowForward, contentDescription = "Go", tint = accentSoft, modifier = Modifier.size(16.dp)) }
                            },
                            modifier = Modifier.weight(1f).height(46.dp),
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(FmCard)
                                .border(1.dp, FmBorder, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            val parts = activePane.currentDir.absolutePath.split('/').filter { it.isNotEmpty() }
                            Text(
                                "/",
                                fontSize = 12.sp,
                                color = accentSoft,
                                modifier = Modifier.clickable { navigateTo(File("/")) }.padding(horizontal = 3.dp),
                            )
                            var acc = ""
                            parts.forEach { seg ->
                                acc += "/$seg"
                                val target = File(acc)
                                Text("›", fontSize = 11.sp, color = FmMuted)
                                Text(
                                    seg,
                                    fontSize = 12.sp,
                                    color = FmText,
                                    maxLines = 1,
                                    modifier = Modifier.clickable { navigateTo(target) }.padding(horizontal = 3.dp),
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = "Edit path",
                                tint = FmMuted,
                                modifier = Modifier.size(14.dp).clickable {
                                    updateActivePane { it.copy(editingPath = true, pathDraft = it.currentDir.absolutePath) }
                                }
                            )
                        }
                    }

                    // Filter box
                    OutlinedTextField(
                        value = activePane.filterQuery,
                        onValueChange = { q -> updateActivePane { it.copy(filterQuery = q) } },
                        placeholder = { Text("Filter…", fontSize = 11.sp) },
                        singleLine = true,
                        modifier = Modifier.width(150.dp).height(46.dp),
                    )

                    ToolbarIcon(
                        if (config.fileViewMode == "grid") Icons.Rounded.ViewList else Icons.Rounded.GridView,
                        "Toggle List/Grid",
                        true,
                    ) {
                        onUpdateConfig(config.copy(fileViewMode = if (config.fileViewMode == "grid") "list" else "grid"))
                    }
                    ToolbarIcon(
                        Icons.Rounded.Visibility,
                        "Toggle hidden files",
                        true,
                        tint = if (config.showHiddenFiles) accentSoft else FmMuted,
                    ) {
                        onUpdateConfig(config.copy(showHiddenFiles = !config.showHiddenFiles))
                    }
                    ToolbarIcon(Icons.Rounded.Terminal, "Open Terminal here", true) {
                        openTerminalIn(activePane.currentDir)
                        statusText = "Opened terminal in ${activePane.currentDir.name.ifBlank { "/" }}"
                    }
                }

                // Secondary Batch Operations Strip
                Row(
                    modifier = Modifier.fillMaxWidth().background(Color(0xFF252525)).padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val sel = selectedFilesOf(activePane)
                    TextButton(onClick = { newNameDraft = ""; showNewDialog = "folder" }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                        Text("+ Folder", fontSize = 11.5.sp, color = FmText)
                    }
                    TextButton(onClick = { newNameDraft = ""; showNewDialog = "file" }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                        Text("+ File", fontSize = 11.5.sp, color = FmText)
                    }
                    if (sel.isNotEmpty()) {
                        TextButton(onClick = {
                            clipboard = FileClipboard(sel.map { it.absolutePath }, isCut = false)
                            statusText = "Copied ${sel.size} item(s)"
                        }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                            Text("Copy", fontSize = 11.5.sp, color = accentSoft)
                        }
                        TextButton(onClick = {
                            clipboard = FileClipboard(sel.map { it.absolutePath }, isCut = true)
                            statusText = "Cut ${sel.size} item(s)"
                        }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                            Text("Cut", fontSize = 11.5.sp, color = accentSoft)
                        }
                        if (sel.size == 1) {
                            TextButton(onClick = {
                                renameTarget = sel.first()
                                renameDraft = sel.first().name
                            }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                Text("Rename", fontSize = 11.5.sp, color = FmText)
                            }
                            TextButton(onClick = { propertiesTarget = sel.first() }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                Text("Properties", fontSize = 11.5.sp, color = FmText)
                            }
                        }
                        if (splitEnabled && inactivePane != null) {
                            TextButton(onClick = {
                                pasteInto(inactivePane.currentDir, FileClipboard(sel.map { it.absolutePath }, false), forceMove = false)
                            }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                Text("Copy → Pane", fontSize = 11.5.sp, color = Color(0xFF6CCB5F))
                            }
                            TextButton(onClick = {
                                pasteInto(inactivePane.currentDir, FileClipboard(sel.map { it.absolutePath }, true), forceMove = true)
                            }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                Text("Move → Pane", fontSize = 11.5.sp, color = Color(0xFFFBBF24))
                            }
                        }
                        TextButton(onClick = {
                            scope.launch {
                                val outName = if (sel.size == 1) "${sel.first().nameWithoutExtension}.zip" else "archive.zip"
                                val out = uniqueTargetFile(activePane.currentDir, outName)
                                statusText = withContext(Dispatchers.IO) { createZipArchive(sel, out) }
                                refreshTick++
                            }
                        }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                            Text("Zip", fontSize = 11.5.sp, color = FmText)
                        }
                        if (sel.size == 1 && sel.first().extension.equals("zip", ignoreCase = true)) {
                            TextButton(onClick = {
                                val z = sel.first()
                                scope.launch {
                                    val dest = uniqueTargetFile(activePane.currentDir, z.nameWithoutExtension)
                                    statusText = withContext(Dispatchers.IO) { extractZipArchiveSafe(z, dest) }
                                    refreshTick++
                                }
                            }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                Text("Extract", fontSize = 11.5.sp, color = Color(0xFF38BDF8))
                            }
                        }
                        if (activePane.currentDir.absolutePath == trashDir.absolutePath) {
                            TextButton(onClick = {
                                scope.launch {
                                    val msg = withContext(Dispatchers.IO) { sel.joinToString("; ") { restoreFromTrash(it) } }
                                    statusText = msg
                                    refreshTick++
                                }
                            }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                Text("Restore", fontSize = 11.5.sp, color = Color(0xFF6CCB5F))
                            }
                        } else {
                            TextButton(onClick = {
                                scope.launch {
                                    val moved = withContext(Dispatchers.IO) { sel.count { moveToTrash(it) } }
                                    updateActivePane { it.copy(selectedPaths = emptySet()) }
                                    statusText = "Moved $moved item(s) to Trash"
                                    refreshTick++
                                }
                            }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                                Text("Trash", fontSize = 11.5.sp, color = Color(0xFFFBBF24))
                            }
                        }
                        TextButton(onClick = { deleteConfirmTargets = sel }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                            Text("Delete", fontSize = 11.5.sp, color = Color(0xFFEF4444))
                        }
                    }
                    if (clipboard != null) {
                        TextButton(onClick = { pasteInto(activePane.currentDir) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                            Text("Paste (${clipboard!!.paths.size})", fontSize = 11.5.sp, color = Color(0xFF6CCB5F), fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    // Sort controls
                    SortField.entries.forEach { sf ->
                        Text(
                            text = if (sortField == sf) "${sf.label}${if (sortAsc) "↑" else "↓"}" else sf.label,
                            fontSize = 11.sp,
                            color = if (sortField == sf) accentSoft else FmMuted,
                            modifier = Modifier.clickable {
                                if (sortField == sf) sortAsc = !sortAsc else { sortField = sf; sortAsc = true }
                            }.padding(horizontal = 4.dp),
                        )
                    }
                }

                // Main 3-column Body: Places | Pane(s) | Information/Preview Panel
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    // Dolphin Places Sidebar
                    LazyColumn(
                        modifier = Modifier.width(196.dp).fillMaxHeight().background(FmSidebar).padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        item { Text("Places", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = FmMuted, modifier = Modifier.padding(4.dp)) }
                        val stdPlaces = listOf(
                            "Home" to home,
                            "Desktop" to File(home, "Desktop"),
                            "Documents" to File(home, "Documents"),
                            "Downloads" to File(home, "Downloads"),
                            "Pictures" to File(home, "Pictures"),
                            "Music" to File(home, "Music"),
                            "Videos" to File(home, "Videos"),
                            "Root (/)" to File("/"),
                            "Trash" to trashDir,
                        ).filter { it.second.exists() }
                        items(stdPlaces) { (label, dir) ->
                            PlaceRow(label, dir == activePane.currentDir, accentSoft) { navigateTo(dir) }
                        }

                        if (config.fileManagerPlaces.isNotEmpty()) {
                            item {
                                Spacer(Modifier.height(8.dp))
                                Text("Bookmarks", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = FmMuted, modifier = Modifier.padding(4.dp))
                            }
                            items(config.fileManagerPlaces) { p ->
                                val f = File(p)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        PlaceRow(f.name.ifBlank { p }, f.absolutePath == activePane.currentDir.absolutePath, accentSoft) { navigateTo(f) }
                                    }
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Remove bookmark",
                                        tint = FmMuted,
                                        modifier = Modifier.size(13.dp).clickable {
                                            onUpdateConfig(config.copy(fileManagerPlaces = config.fileManagerPlaces - p))
                                        }
                                    )
                                }
                            }
                        }

                        item {
                            TextButton(onClick = {
                                val path = activePane.currentDir.absolutePath
                                if (!config.fileManagerPlaces.contains(path)) {
                                    onUpdateConfig(config.copy(fileManagerPlaces = config.fileManagerPlaces + path))
                                    statusText = "Bookmarked ${activePane.currentDir.name}"
                                }
                            }) { Text("+ Bookmark folder", fontSize = 11.sp, color = accentSoft) }
                        }

                        if (mountedDrives.isNotEmpty()) {
                            item {
                                Spacer(Modifier.height(6.dp))
                                Text("Devices", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = FmMuted, modifier = Modifier.padding(4.dp))
                            }
                            items(mountedDrives) { drv ->
                                PlaceRow(drv.name, drv == activePane.currentDir, accentSoft) { navigateTo(drv) }
                            }
                        }
                    }

                    // Left Pane
                    FilePaneView(
                        pane = leftPane,
                        focused = !splitEnabled || !rightPaneFocused,
                        showHidden = config.showHiddenFiles,
                        gridMode = config.fileViewMode == "grid",
                        sortField = sortField,
                        sortAsc = sortAsc,
                        refreshTick = refreshTick,
                        accentSoft = accentSoft,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onFocus = { rightPaneFocused = false },
                        onOpenDir = { navigateTo(it, inRight = false) },
                        onOpenFile = { f -> SystemControls.openUrl(f.absolutePath) },
                        onUpdateSelection = { sel ->
                            val idx = activeTabIndex.coerceIn(0, tabs.lastIndex)
                            tabs = tabs.toMutableList().apply { set(idx, get(idx).copy(selectedPaths = sel)) }
                        },
                    )

                    // Optional Right Pane (Dolphin Split View)
                    if (splitEnabled) {
                        VerticalDivider(color = FmBorder)
                        FilePaneView(
                            pane = rightPane,
                            focused = rightPaneFocused,
                            showHidden = config.showHiddenFiles,
                            gridMode = config.fileViewMode == "grid",
                            sortField = sortField,
                            sortAsc = sortAsc,
                            refreshTick = refreshTick,
                            accentSoft = accentSoft,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            onFocus = { rightPaneFocused = true },
                            onOpenDir = { navigateTo(it, inRight = true) },
                            onOpenFile = { f -> SystemControls.openUrl(f.absolutePath) },
                            onUpdateSelection = { sel -> rightPane = rightPane.copy(selectedPaths = sel) },
                        )
                    }

                    // Optional Dolphin Information / Preview Panel
                    if (showInfoPanel) {
                        VerticalDivider(color = FmBorder)
                        val previewFile = selectedFilesOf(activePane).firstOrNull()
                        Column(
                            modifier = Modifier.width(230.dp).fillMaxHeight().background(FmSidebar).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text("Information", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = FmMuted)
                            if (previewFile == null) {
                                Text(activePane.currentDir.name.ifBlank { "/" }, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = FmText)
                                Text("Select a file or folder to inspect details and preview.", fontSize = 11.5.sp, color = FmMuted)
                            } else {
                                Text(previewFile.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = FmText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(if (previewFile.isDirectory) "Folder" else "File (${previewFile.extension.ifBlank { "binary" }})", fontSize = 11.5.sp, color = accentSoft)
                                Text("Size: ${formatBytes(if (previewFile.isDirectory) 0L else previewFile.length())}", fontSize = 11.5.sp, color = FmMuted)
                                Text("Modified: ${formatDate(previewFile.lastModified())}", fontSize = 11.5.sp, color = FmMuted)
                                Text("Perms: ${readPosixPerms(previewFile)}", fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = FmMuted)
                                OutlinedButton(onClick = {
                                    ClipboardHistory.copyToClipboard(previewFile.absolutePath)
                                    statusText = "Copied path"
                                }) { Text("Copy Path", fontSize = 11.sp) }

                                if (previewFile.isFile && previewFile.extension.lowercase() in TEXT_EXTS && previewFile.length() < 120_000) {
                                    val snippet by produceState(initialValue = "", previewFile.absolutePath, refreshTick) {
                                        value = withContext(Dispatchers.IO) {
                                            try {
                                                previewFile.inputStream().bufferedReader().use { reader ->
                                                    val buf = CharArray(900)
                                                    val n = reader.read(buf)
                                                    if (n > 0) String(buf, 0, n) else ""
                                                }
                                            } catch (_: Exception) { "" }
                                        }
                                    }
                                    if (snippet.isNotEmpty()) {
                                        Surface(color = FmBg, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth().weight(1f)) {
                                            Text(
                                                snippet,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 10.sp,
                                                color = FmText,
                                                modifier = Modifier.padding(8.dp),
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Status Bar
                Row(
                    modifier = Modifier.fillMaxWidth().background(Color(0xFF1A1A1A)).padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        statusText.ifBlank { "${activePane.selectedPaths.size} selected · ${activePane.currentDir.absolutePath}" },
                        fontSize = 11.sp,
                        color = FmMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text("Free space: ${formatBytes(activePane.currentDir.usableSpace)}", fontSize = 11.sp, color = FmMuted)
                }
            }
        }
    }

    // New Folder / File Dialog
    if (showNewDialog != null) {
        val isFolder = showNewDialog == "folder"
        Dialog(onDismissRequest = { showNewDialog = null }) {
            Surface(color = FmCard, shape = RoundedCornerShape(12.dp), modifier = Modifier.width(360.dp).border(1.dp, FmBorder, RoundedCornerShape(12.dp))) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (isFolder) "New Folder" else "New Empty File", fontWeight = FontWeight.Bold, color = FmText)
                    OutlinedTextField(value = newNameDraft, onValueChange = { newNameDraft = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { showNewDialog = null }) { Text("Cancel") }
                        Button(onClick = {
                            val clean = sanitizeEntryName(newNameDraft)
                            if (clean != null) {
                                val target = File(activePane.currentDir, clean)
                                if (isFolder) target.mkdirs() else target.createNewFile()
                                refreshTick++
                                statusText = "Created $clean"
                            } else {
                                statusText = "Invalid name"
                            }
                            showNewDialog = null
                        }) { Text("Create") }
                    }
                }
            }
        }
    }

    // Rename Dialog
    if (renameTarget != null) {
        Dialog(onDismissRequest = { renameTarget = null }) {
            Surface(color = FmCard, shape = RoundedCornerShape(12.dp), modifier = Modifier.width(360.dp).border(1.dp, FmBorder, RoundedCornerShape(12.dp))) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Rename", fontWeight = FontWeight.Bold, color = FmText)
                    OutlinedTextField(value = renameDraft, onValueChange = { renameDraft = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
                        Button(onClick = {
                            val src = renameTarget!!
                            val clean = sanitizeEntryName(renameDraft)
                            if (clean != null) {
                                val ok = src.renameTo(File(src.parentFile, clean))
                                statusText = if (ok) "Renamed to $clean" else "Rename failed"
                                refreshTick++
                            } else {
                                statusText = "Invalid name"
                            }
                            renameTarget = null
                        }) { Text("Save") }
                    }
                }
            }
        }
    }

    // Permanent Delete Confirmation
    if (deleteConfirmTargets != null) {
        val list = deleteConfirmTargets!!
        Dialog(onDismissRequest = { deleteConfirmTargets = null }) {
            Surface(color = FmCard, shape = RoundedCornerShape(12.dp), modifier = Modifier.width(380.dp).border(1.dp, FmBorder, RoundedCornerShape(12.dp))) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Permanently delete ${list.size} item(s)?", fontWeight = FontWeight.Bold, color = FmText)
                    Text("This bypasses Trash and cannot be undone.", fontSize = 12.sp, color = FmMuted)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        TextButton(onClick = { deleteConfirmTargets = null }) { Text("Cancel") }
                        Button(
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                            onClick = {
                                scope.launch {
                                    withContext(Dispatchers.IO) { list.forEach { it.deleteRecursively() } }
                                    updateActivePane { it.copy(selectedPaths = emptySet()) }
                                    statusText = "Deleted ${list.size} item(s)"
                                    refreshTick++
                                }
                                deleteConfirmTargets = null
                            }
                        ) { Text("Delete Forever") }
                    }
                }
            }
        }
    }

    // Properties Dialog
    if (propertiesTarget != null) {
        val target = propertiesTarget!!
        var computedSize by remember(target.absolutePath) { mutableStateOf<Long?>(if (target.isFile) target.length() else null) }
        var isExec by remember(target.absolutePath) { mutableStateOf(target.canExecute()) }
        LaunchedEffect(target.absolutePath) {
            if (target.isDirectory) {
                computedSize = withContext(Dispatchers.IO) { folderSizeBytes(target) }
            }
        }
        Dialog(onDismissRequest = { propertiesTarget = null }) {
            Surface(color = FmCard, shape = RoundedCornerShape(12.dp), modifier = Modifier.width(420.dp).border(1.dp, FmBorder, RoundedCornerShape(12.dp))) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Properties — ${target.name}", fontWeight = FontWeight.Bold, color = FmText)
                    Text("Path: ${target.absolutePath}", fontSize = 11.5.sp, fontFamily = FontFamily.Monospace, color = FmMuted)
                    Text("Type: ${if (target.isDirectory) "Directory" else "File"}", fontSize = 12.sp, color = FmText)
                    Text("Size: ${computedSize?.let { formatBytes(it) } ?: "Calculating…"}", fontSize = 12.sp, color = FmText)
                    Text("Modified: ${formatDate(target.lastModified())}", fontSize = 12.sp, color = FmText)
                    Text("Permissions: ${readPosixPerms(target)}", fontSize = 12.sp, fontFamily = FontFamily.Monospace, color = FmText)
                    if (target.isFile) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = isExec, onCheckedChange = {
                                isExec = it
                                target.setExecutable(it)
                            })
                            Text("Allow executing file as program", fontSize = 12.sp, color = FmText)
                        }
                    }
                    Button(onClick = { propertiesTarget = null }, modifier = Modifier.align(Alignment.End)) { Text("Close") }
                }
            }
        }
    }
}

@Composable
private fun PlaceRow(label: String, active: Boolean, accentSoft: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(7.dp))
            .background(if (active) accentSoft.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(Icons.Rounded.Folder, contentDescription = null, tint = if (active) accentSoft else FmMuted, modifier = Modifier.size(15.dp))
        Text(label, fontSize = 12.sp, color = if (active) FmText else FmMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ToolbarIcon(icon: ImageVector, desc: String, enabled: Boolean, tint: Color = FmText, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(32.dp)) {
        Icon(icon, contentDescription = desc, tint = if (enabled) tint else FmMuted.copy(alpha = 0.35f), modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun FilePaneView(
    pane: PaneState,
    focused: Boolean,
    showHidden: Boolean,
    gridMode: Boolean,
    sortField: SortField,
    sortAsc: Boolean,
    refreshTick: Int,
    accentSoft: Color,
    modifier: Modifier,
    onFocus: () -> Unit,
    onOpenDir: (File) -> Unit,
    onOpenFile: (File) -> Unit,
    onUpdateSelection: (Set<String>) -> Unit,
) {
    val entries by produceState(initialValue = emptyList<EntryMeta>(), pane.currentDir.absolutePath, showHidden, pane.filterQuery, sortField, sortAsc, refreshTick) {
        value = withContext(Dispatchers.IO) {
            val raw = pane.currentDir.listFiles()?.toList().orEmpty()
                .filter { showHidden || !it.name.startsWith(".") }
                .filter { pane.filterQuery.isBlank() || it.name.contains(pane.filterQuery, ignoreCase = true) }
                .map { EntryMeta(it, it.isDirectory, if (it.isFile) it.length() else 0L, it.lastModified(), it.extension.lowercase()) }
            val fieldComp: Comparator<EntryMeta> = when (sortField) {
                SortField.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.file.name }
                SortField.SIZE -> compareBy { it.sizeBytes }
                SortField.MODIFIED -> compareBy { it.modifiedMs }
                SortField.TYPE -> compareBy<EntryMeta> { it.ext }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.file.name }
            }
            val finalComp = compareBy<EntryMeta> { !it.isDir }.then(if (sortAsc) fieldComp else fieldComp.reversed())
            raw.sortedWith(finalComp)
        }
    }

    Box(
        modifier = modifier
            .background(FmBg)
            .border(1.dp, if (focused) accentSoft.copy(alpha = 0.45f) else Color.Transparent)
            .clickable(onClick = onFocus)
            .padding(8.dp)
    ) {
        if (entries.isEmpty()) {
            Text("Folder is empty", fontSize = 12.sp, color = FmMuted, modifier = Modifier.align(Alignment.Center))
        } else if (gridMode) {
            LazyVerticalGrid(columns = GridCells.Adaptive(minSize = 128.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(entries, key = { it.file.absolutePath }) { meta ->
                    val selected = pane.selectedPaths.contains(meta.file.absolutePath)
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) accentSoft.copy(alpha = 0.22f) else FmCard)
                            .border(1.dp, if (selected) accentSoft else FmBorder, RoundedCornerShape(10.dp))
                            .clickable {
                                onFocus()
                                if (selected) {
                                    if (meta.isDir) onOpenDir(meta.file) else onOpenFile(meta.file)
                                } else {
                                    onUpdateSelection(setOf(meta.file.absolutePath))
                                }
                            }
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            if (meta.isDir) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                            contentDescription = null,
                            tint = if (meta.isDir) accentSoft else FmMuted,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(meta.file.name, fontSize = 11.5.sp, color = FmText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(entries, key = { it.file.absolutePath }) { meta ->
                    val selected = pane.selectedPaths.contains(meta.file.absolutePath)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (selected) accentSoft.copy(alpha = 0.22f) else Color.Transparent)
                            .clickable {
                                onFocus()
                                if (selected) {
                                    if (meta.isDir) onOpenDir(meta.file) else onOpenFile(meta.file)
                                } else {
                                    onUpdateSelection(setOf(meta.file.absolutePath))
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = selected,
                            onCheckedChange = { chk ->
                                onFocus()
                                onUpdateSelection(if (chk) pane.selectedPaths + meta.file.absolutePath else pane.selectedPaths - meta.file.absolutePath)
                            },
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Icon(
                            if (meta.isDir) Icons.Rounded.Folder else Icons.Rounded.InsertDriveFile,
                            contentDescription = null,
                            tint = if (meta.isDir) accentSoft else FmMuted,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(meta.file.name, fontSize = 12.5.sp, color = FmText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(if (meta.isDir) "—" else formatBytes(meta.sizeBytes), fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = FmMuted, modifier = Modifier.width(82.dp))
                        Text(formatDate(meta.modifiedMs), fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = FmMuted, modifier = Modifier.width(126.dp))
                    }
                }
            }
        }
    }
}
