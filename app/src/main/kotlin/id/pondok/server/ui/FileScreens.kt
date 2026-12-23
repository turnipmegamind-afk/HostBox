package id.pondok.server.ui

import id.pondok.server.tr
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.pondok.server.R
import id.pondok.server.runtime.DocumentNode
import id.pondok.server.runtime.Entry
import id.pondok.server.runtime.FileManager

private val shortcuts = listOf("Website" to "/var/www", "Bot" to "/root/bots", "Script" to "/root/scripts", "Rumah" to "/root")

private fun size(bytes: Long) = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> "${bytes / (1024 * 1024)} MB"
}

private sealed class Ask {
    object NewFile : Ask()
    object NewFolder : Ask()
    data class Rename(val entry: Entry) : Ask()
    data class Delete(val entry: Entry) : Ask()
    data class DeleteMany(val paths: List<String>) : Ask()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FilesScreen(vm: MainViewModel) {
    if (!vm.paths.installed) {
        Page { Text(tr("Berkas akan tersedia setelah server disiapkan melalui tab Bot atau Website.", "Files become available after you set up the server from the Bot or Website tab.")) }
        return
    }
    val context = LocalContext.current
    var dir by remember { mutableStateOf("/var/www") }
    var version by remember { mutableIntStateOf(0) }
    var entries by remember { mutableStateOf(emptyList<Entry>()) }
    var editing by remember { mutableStateOf<Pair<String, String>?>(null) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var adding by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    /** Paths waiting to be pasted; the flag is true for move. */
    var clipboard by remember { mutableStateOf<Pair<List<String>, Boolean>?>(null) }
    var conflicts by remember { mutableStateOf(0) }
    var downloading by remember { mutableStateOf<Entry?>(null) }

    fun act(block: suspend () -> Unit) = vm.io {
        working = true
        try { block() } finally { working = false; version++ }
    }
    fun openFile(path: String) = vm.io { editing = path to vm.files.read(path) }

    fun paste(mode: FileManager.Conflict) {
        val (sources, move) = clipboard ?: return
        conflicts = 0
        act { vm.files.paste(sources, dir, move, mode); clipboard = null }
    }

    LaunchedEffect(dir) { selected = emptySet() }
    LaunchedEffect(dir, version) {
        vm.io {
            if (shortcuts.any { it.second == dir }) vm.paths.guest(dir).mkdirs()
            entries = vm.files.list(dir)
        }
    }

    val upload = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris: List<Uri> ->
        if (uris.isNotEmpty()) act {
            for (uri in uris) {
                val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: tr("berkas", "file")
                val input = context.contentResolver.openInputStream(uri) ?: error(tr("Gagal membuka ${name}", "Could not open ${name}"))
                vm.files.import(dir, name.replace('/', '_'), input)
            }
            vm.controller.message.value = tr("${uris.size} berkas berhasil ditambahkan", "${uris.size} files added")
        }
    }
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) act {
            val count = vm.files.importFolder(dir, DocumentNode.fromTree(context, uri))
            vm.controller.message.value = tr("Folder berhasil ditambahkan ($count berkas)", "Folder added ($count files)")
        }
    }
    val download = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri: Uri? ->
        val entry = downloading
        if (uri != null && entry != null) act {
            val out = context.contentResolver.openOutputStream(uri) ?: error(tr("Gagal menyimpan ${entry.name}", "Could not save ${entry.name}"))
            vm.files.export(entry.path, out)
            vm.controller.message.value = tr("${entry.name} berhasil disimpan ke perangkat", "${entry.name} saved to your phone")
        }
    }

    val opened = editing
    if (opened != null) {
        val (path, original) = opened
        Editor(path, original, onClose = { editing = null }, onSave = { text ->
            act { vm.files.write(path, text); editing = path to text; vm.controller.message.value = tr("Perubahan disimpan", "Changes saved") }
        })
        return
    }

    BackHandler(enabled = dir != "/" || selected.isNotEmpty()) {
        if (selected.isNotEmpty()) selected = emptySet() else dir = dir.substringBeforeLast('/').ifEmpty { "/" }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                shortcuts.forEach { (label, path) -> FilterChip(dir == path, { dir = path }, { Text(if (label == "Rumah") tr("Folder utama", "Home") else label) }) }
            }
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(dir, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (dir != "/") TextButton({ dir = dir.substringBeforeLast('/').ifEmpty { "/" } }) { Text(tr("Ke atas", "Up")) }
            }
            if (working) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (selected.isNotEmpty()) Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Text(tr("${selected.size} dipilih", "${selected.size} selected"), fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        TextButton({ selected = entries.map { it.path }.toSet() }) { Text(tr("Pilih semua", "Select all")) }
                        TextButton({ clipboard = selected.toList() to false; selected = emptySet() }) { Text(tr("Salin", "Copy")) }
                        TextButton({ clipboard = selected.toList() to true; selected = emptySet() }) { Text(tr("Pindahkan", "Move")) }
                        TextButton({ ask = Ask.DeleteMany(selected.toList()) }) { Text(tr("Hapus", "Delete")) }
                        TextButton({ selected = emptySet() }) { Text(tr("Batal", "Cancel")) }
                    }
                }
            }
            clipboard?.let { (sources, move) ->
                Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (move) tr("Pindahkan ${sources.size} item", "Move ${sources.size} items") else tr("Salin ${sources.size} item", "Copy ${sources.size} items"), Modifier.weight(1f))
                        TextButton({
                            val names = entries.map { it.name }.toSet()
                            conflicts = sources.count { it.substringAfterLast('/') in names }
                            if (conflicts == 0) paste(FileManager.Conflict.KEEP_BOTH)
                        }) { Text(tr("Tempel di sini", "Paste here")) }
                        TextButton({ clipboard = null }) { Text(tr("Batal", "Cancel")) }
                    }
                }
            }
            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 96.dp)) {
                if (entries.isEmpty()) item {
                    Text(tr("Folder ini kosong. Ketuk + untuk menambahkan berkas. Tekan lama sebuah item untuk memilih beberapa sekaligus.", "This folder is empty. Tap + to add files. Long-press an item to select several at once."), Modifier.padding(24.dp))
                }
                items(entries, key = { it.path }) { entry ->
                    var menu by remember { mutableStateOf(false) }
                    val marked = entry.path in selected
                    fun toggle() { selected = if (marked) selected - entry.path else selected + entry.path }
                    Row(
                        Modifier.fillMaxWidth().combinedClickable(
                            onLongClick = { toggle() },
                            onClick = {
                                when {
                                    selected.isNotEmpty() -> toggle()
                                    entry.directory -> dir = entry.path
                                    else -> openFile(entry.path)
                                }
                            },
                        ).padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (selected.isNotEmpty()) Checkbox(marked, { toggle() })
                        Icon(
                            painterResource(if (entry.directory) R.drawable.ic_folder else R.drawable.ic_file), null,
                            tint = if (entry.directory) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Column(Modifier.weight(1f)) {
                            Text(entry.name, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (entry.directory) "Folder" else size(entry.bytes), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box {
                            IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, tr("Opsi untuk ${entry.name}", "Options for ${entry.name}")) }
                            DropdownMenu(menu, { menu = false }) {
                                fun choose(action: () -> Unit) { menu = false; action() }
                                DropdownMenuItem({ Text(tr("Ganti nama", "Rename")) }, { choose { ask = Ask.Rename(entry) } })
                                DropdownMenuItem({ Text(tr("Salin", "Copy")) }, { choose { clipboard = listOf(entry.path) to false } })
                                DropdownMenuItem({ Text(tr("Pindahkan", "Move")) }, { choose { clipboard = listOf(entry.path) to true } })
                                if (!entry.directory) DropdownMenuItem({ Text(tr("Simpan ke perangkat", "Save to phone")) }, { choose { downloading = entry; download.launch(entry.name) } })
                                DropdownMenuItem({ Text(tr("Hapus", "Delete"), color = MaterialTheme.colorScheme.error) }, { choose { ask = Ask.Delete(entry) } })
                            }
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
            FloatingActionButton({ adding = true }) { Icon(Icons.Filled.Add, tr("Tambah", "Add")) }
            DropdownMenu(adding, { adding = false }) {
                fun choose(action: () -> Unit) { adding = false; action() }
                DropdownMenuItem({ Text(tr("Berkas baru", "New file")) }, { choose { ask = Ask.NewFile } })
                DropdownMenuItem({ Text(tr("Folder baru", "New folder")) }, { choose { ask = Ask.NewFolder } })
                DropdownMenuItem({ Text(tr("Impor berkas dari perangkat", "Import files from phone")) }, { choose { upload.launch(arrayOf("*/*")) } })
                DropdownMenuItem({ Text(tr("Impor folder dari perangkat", "Import folder from phone")) }, { choose { folder.launch(null) } })
            }
        }
    }

    if (conflicts > 0) AlertDialog(
        onDismissRequest = { conflicts = 0 },
        title = { Text(tr("$conflicts nama sudah digunakan", "$conflicts names already exist")) },
        text = {
            Column {
                TextButton({ paste(FileManager.Conflict.REPLACE) }) { Text(tr("Timpa berkas lama", "Replace existing")) }
                TextButton({ paste(FileManager.Conflict.SKIP) }) { Text(tr("Lewati yang sudah ada", "Skip existing")) }
                TextButton({ paste(FileManager.Conflict.KEEP_BOTH) }) { Text(tr("Simpan keduanya (diberi nomor)", "Keep both (numbered)")) }
            }
        },
        confirmButton = { TextButton({ conflicts = 0 }) { Text(tr("Batal", "Cancel")) } },
    )

    when (val current = ask) {
        null -> Unit
        is Ask.Delete -> AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text(tr("Hapus ${current.entry.name}?", "Delete ${current.entry.name}?")) },
            text = { Text(if (current.entry.directory) tr("Folder beserta seluruh isinya akan dihapus secara permanen.", "The folder and everything in it will be permanently deleted.") else tr("Berkas akan dihapus secara permanen.", "The file will be permanently deleted.")) },
            confirmButton = { TextButton({ ask = null; act { vm.files.delete(current.entry.path) } }) { Text(tr("Hapus", "Delete")) } },
            dismissButton = { TextButton({ ask = null }) { Text(tr("Batal", "Cancel")) } },
        )
        is Ask.DeleteMany -> AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text(tr("Hapus ${current.paths.size} item?", "Delete ${current.paths.size} items?")) },
            text = { Text(tr("Item terpilih, termasuk isi folder, akan dihapus secara permanen.", "The selected items, including folder contents, will be permanently deleted.")) },
            confirmButton = { TextButton({ ask = null; selected = emptySet(); act { current.paths.forEach(vm.files::delete) } }) { Text(tr("Hapus", "Delete")) } },
            dismissButton = { TextButton({ ask = null }) { Text(tr("Batal", "Cancel")) } },
        )
        is Ask.NewFile -> NameDialog(tr("Berkas baru", "New file"), "", "index.php", { ask = null }) { name ->
            act { val path = vm.files.createFile(dir, name); editing = path to "" }
        }
        is Ask.NewFolder -> NameDialog(tr("Folder baru", "New folder"), "", tr("gambar", "images"), { ask = null }) { name ->
            act { vm.files.createDirectory(dir, name) }
        }
        is Ask.Rename -> NameDialog(tr("Ganti nama", "Rename"), current.entry.name, "", { ask = null }) { name ->
            act { vm.files.rename(current.entry.path, name) }
        }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, example: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text(title) },
        text = {
            OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(tr("Nama", "Name")) },
                placeholder = { Text(example) })
        },
        confirmButton = { TextButton({ onDismiss(); onDone(name.trim()) }, enabled = name.isNotBlank()) { Text(tr("Simpan", "Save")) } },
        dismissButton = { TextButton(onDismiss) { Text(tr("Batal", "Cancel")) } },
    )
}

@Composable
private fun Editor(path: String, original: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    var text by remember(path) { mutableStateOf(original) }
    var discard by remember { mutableStateOf(false) }
    val changed = text != original
    fun close() { if (changed) discard = true else onClose() }
    BackHandler { close() }
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ close() }) { Text(tr("Tutup", "Close")) }
            Text(path.substringAfterLast('/'), Modifier.weight(1f), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Button({ onSave(text) }, enabled = changed) { Text(tr("Simpan", "Save")) }
        }
        TextField(text, { text = it }, Modifier.fillMaxWidth().weight(1f),
            textStyle = LocalTextStyle.current.copy(fontFamily = FontFamily.Monospace, fontSize = 13.sp))
    }
    if (discard) AlertDialog(
        onDismissRequest = { discard = false }, title = { Text(tr("Buang perubahan?", "Discard changes?")) }, text = { Text(tr("Ada perubahan yang belum disimpan.", "You have unsaved changes.")) },
        confirmButton = { TextButton({ discard = false; onClose() }) { Text(tr("Buang", "Discard")) } },
        dismissButton = { TextButton({ discard = false }) { Text(tr("Lanjutkan mengedit", "Keep editing")) } },
    )
}
