package dev.bondarenko.fujirecipes.ui.lab

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import dev.bondarenko.fujirecipes.FujiRecipesApp
import dev.bondarenko.fujirecipes.R
import dev.bondarenko.fujirecipes.core.settings.UiPreferences
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class RafDocument(val uri: Uri, val name: String, val modified: Long)

@Composable
internal fun rememberRawLabFolderChooser(
    preferences: UiPreferences,
    onSaved: (Uri) -> Unit = {},
): (Uri?) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val openTree = remember { ActivityResultContracts.OpenDocumentTree() }
    val chooser = rememberLauncherForActivityResult(openTree) { folder ->
        if (folder != null) {
            scope.launch {
                try {
                    context.contentResolver.takePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    preferences.setRawLabStartFolder(folder.toString())
                    onSaved(folder)
                } catch (_: IOException) {
                    Toast.makeText(context, R.string.lab_start_folder_save_failed, Toast.LENGTH_SHORT).show()
                } catch (_: SecurityException) {
                    Toast.makeText(context, R.string.lab_start_folder_save_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    return chooser::launch
}

@Composable
internal fun rememberRawLabFilePicker(onFilesPicked: (List<Uri>) -> Unit): () -> Unit {
    val context = LocalContext.current
    val preferences = (context.applicationContext as FujiRecipesApp).container.uiPreferences
    val scope = rememberCoroutineScope()
    var setup by rememberSaveable { mutableStateOf(false) }
    var suggestedFile by rememberSaveable { mutableStateOf<Uri?>(null) }
    var folderFiles by remember { mutableStateOf<List<RafDocument>?>(null) }
    var folder by rememberSaveable { mutableStateOf<Uri?>(null) }
    var opening by remember { mutableStateOf(false) }
    val openDocuments = remember { ActivityResultContracts.OpenMultipleDocuments() }
    val browse = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uris = openDocuments.parseResult(result.resultCode, result.data)
        if (uris.isNotEmpty()) {
            onFilesPicked(uris)
            scope.launch {
                try {
                    if (preferences.rawLabFolderPrompt.first()) {
                        val currentFolder = preferences.rawLabStartFolder.first()?.takeIf(String::isNotEmpty)?.toUri()
                        val knownFiles = withContext(Dispatchers.IO) {
                            currentFolder?.let { context.contentResolver.readRafs(it) }
                        }
                        suggestedFile = uris.firstOrNull { !it.isInRawLabFolder(currentFolder, knownFiles) }
                    }
                } catch (_: IOException) {
                    // Import can proceed if the folder preference cannot be read.
                }
            }
        }
    }

    fun browseFiles(initial: Uri?) {
        val intent = openDocuments.createIntent(context, arrayOf("*/*"))
        if (initial != null) intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, initial)
        browse.launch(intent)
    }

    fun openFolder(initial: Uri?) {
        folder = initial
        opening = true
        scope.launch {
            val files = try {
                withContext(Dispatchers.IO) { initial?.let { context.contentResolver.readRafs(it) } }
            } finally {
                opening = false
            }
            if (files == null) browseFiles(initial) else folderFiles = files
        }
    }

    val chooseSetupFolder = rememberRawLabFolderChooser(preferences) { openFolder(it) }
    val chooseSuggestedFolder = rememberRawLabFolderChooser(preferences)

    if (setup) {
        AlertDialog(
            onDismissRequest = { setup = false },
            title = { Text(stringResource(R.string.lab_start_folder_title)) },
            text = { Text(stringResource(R.string.lab_start_folder_body)) },
            confirmButton = {
                TextButton(onClick = {
                    setup = false
                    chooseSetupFolder(folder)
                }) { Text(stringResource(R.string.lab_start_folder_choose)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    setup = false
                    scope.launch {
                        try {
                            preferences.setRawLabStartFolder(null)
                        } catch (_: IOException) {
                            Toast.makeText(context, R.string.lab_start_folder_save_failed, Toast.LENGTH_SHORT).show()
                        }
                        browseFiles(folder)
                    }
                }) { Text(stringResource(R.string.lab_start_folder_skip)) }
            },
        )
    }

    suggestedFile?.let { file ->
        AlertDialog(
            onDismissRequest = { suggestedFile = null },
            title = { Text(stringResource(R.string.lab_change_folder_title)) },
            text = { Text(stringResource(R.string.lab_change_folder_body)) },
            confirmButton = {
                TextButton(onClick = {
                    suggestedFile = null
                    chooseSuggestedFolder(file)
                }) { Text(stringResource(R.string.lab_start_folder_choose)) }
            },
            dismissButton = {
                Column {
                    TextButton(onClick = { suggestedFile = null }) {
                        Text(stringResource(R.string.lab_start_folder_keep))
                    }
                    TextButton(onClick = {
                        suggestedFile = null
                        scope.launch {
                            try {
                                preferences.disableRawLabFolderPrompt()
                            } catch (_: IOException) {
                                Toast.makeText(context, R.string.lab_start_folder_save_failed, Toast.LENGTH_SHORT).show()
                            }
                        }
                    }) { Text(stringResource(R.string.lab_start_folder_dont_ask)) }
                }
            },
        )
    }

    folderFiles?.let { files ->
        RawLabFolderDialog(
            files = files,
            onDismiss = { folderFiles = null },
            onBrowse = {
                folderFiles = null
                browseFiles(folder)
            },
            onOpen = {
                folderFiles = null
                onFilesPicked(it)
            },
        )
    }

    return {
        if (!opening) {
            opening = true
            scope.launch {
                val saved = try {
                    preferences.rawLabStartFolder.first()
                } catch (_: IOException) {
                    ""
                } finally {
                    opening = false
                }
                folder = saved?.takeIf(String::isNotEmpty)?.toUri()
                if (saved == null || folder?.let { !DocumentsContract.isTreeUri(it) } == true) {
                    setup = true
                } else {
                    openFolder(folder)
                }
            }
        }
    }
}

@Composable
private fun RawLabFolderDialog(
    files: List<RafDocument>,
    onDismiss: () -> Unit,
    onBrowse: () -> Unit,
    onOpen: (List<Uri>) -> Unit,
) {
    var selected by remember(files) { mutableStateOf(setOf<Uri>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lab_start_folder_title)) },
        text = {
            if (files.isEmpty()) {
                Text(stringResource(R.string.lab_start_folder_empty))
            } else {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(files, key = { it.uri.toString() }) { file ->
                        val checked = file.uri in selected
                        ListItem(
                            headlineContent = { Text(file.name) },
                            leadingContent = { Checkbox(checked, onCheckedChange = null) },
                            modifier = Modifier.toggleable(checked, role = Role.Checkbox) { select ->
                                selected = if (select) selected + file.uri else selected - file.uri
                            },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = selected.isNotEmpty(),
                onClick = { onOpen(files.filter { it.uri in selected }.map { it.uri }) },
            ) { Text(stringResource(R.string.lab_action_open_selected)) }
        },
        dismissButton = {
            TextButton(onClick = onBrowse) { Text(stringResource(R.string.lab_action_browse_files)) }
        },
    )
}

private fun ContentResolver.readRafs(folder: Uri): List<RafDocument>? {
    if (!DocumentsContract.isTreeUri(folder)) return null
    return try {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(
            folder, DocumentsContract.getTreeDocumentId(folder),
        )
        val columns = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_LAST_MODIFIED, Document.COLUMN_MIME_TYPE,
        )
        query(children, columns, null, null, null)?.use { cursor ->
            buildList {
                while (cursor.moveToNext()) {
                    val name = cursor.getString(1) ?: continue
                    if (cursor.getString(3) != Document.MIME_TYPE_DIR && name.endsWith(".raf", ignoreCase = true)) {
                        val uri = DocumentsContract.buildDocumentUriUsingTree(folder, cursor.getString(0))
                        add(RafDocument(uri, name, cursor.getLong(2)))
                    }
                }
            }.sortedWith(compareByDescending<RafDocument> { it.modified }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        }
    } catch (_: SecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

private fun Uri.isInRawLabFolder(folder: Uri?, knownFiles: List<RafDocument>?): Boolean {
    if (folder == null || authority != folder.authority || knownFiles == null) return false
    val id = runCatching { DocumentsContract.getDocumentId(this) }.getOrNull() ?: return false
    return knownFiles.any { DocumentsContract.getDocumentId(it.uri) == id }
}
