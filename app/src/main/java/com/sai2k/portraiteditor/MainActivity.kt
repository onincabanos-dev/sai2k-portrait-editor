package com.sai2k.portraiteditor

import android.net.Uri
import android.provider.DocumentsContract
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.graphics.Bitmap
import android.graphics.BitmapFactory

private val AppBackground = Color(0xFF070B13)
private val NavyPanel = Color(0xFF101A2A)
private val NavyPanelRaised = Color(0xFF15243A)
private val BlueAccent = Color(0xFF438BFF)
private val MainText = Color(0xFFF4F7FC)
private val MutedText = Color(0xFF8998AC)

private data class DecodedPortrait(val record: PortraitRecord, val bitmap: Bitmap?, val error: String? = null)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PortraitEditorApp() }
    }
}

@Composable
private fun PortraitEditorApp() {
    var cdfName by remember { mutableStateOf("No PORTRAIT.CDF selected") }
    var status by remember { mutableStateOf("Select your game PORTRAIT.CDF to begin.") }
    var search by remember { mutableStateOf("") }
    var currentPage by remember { mutableIntStateOf(0) }
    var index by remember { mutableStateOf<CdfIndex?>(null) }
    var cdfBytes by remember { mutableStateOf<ByteArray?>(null) }
    var decodedPage by remember { mutableStateOf<List<DecodedPortrait>>(emptyList()) }
    var decodingPage by remember { mutableStateOf(false) }
    var selectedPortrait by remember { mutableStateOf<DecodedPortrait?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var exportFolderUri by remember { mutableStateOf<Uri?>(null) }
    var replacementTargetCode by remember { mutableStateOf<String?>(null) }
    val replacementBitmaps = remember { mutableStateMapOf<String, Bitmap>() }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                scanning = true
                index = null
                cdfBytes = null
                decodedPage = emptyList()
                search = ""
                currentPage = 0
                cdfName = uri.lastPathSegment ?: "PORTRAIT.CDF selected"
                status = "Reading and validating CDF records. Please wait…"
                try {
                    val result = withContext(Dispatchers.IO) {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: error("Android could not open the selected file.")
                        CdfReader.scan(bytes) to bytes
                    }
                    index = result.first
                    cdfBytes = result.second
                    status = "Read-only scan complete. Loading portrait previews…"
                } catch (error: Exception) {
                    status = "Scan stopped safely: ${error.message ?: "Unknown error"}. Original CDF was not modified."
                } finally {
                    scanning = false
                }
            }
        }
    }

    val exportFolderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                exportFolderUri = uri
                status = "Export folder selected. Ready to rebuild and save the edited CDF."
            } catch (error: Exception) {
                status = "Could not access export folder: ${error.message ?: "permission error"}"
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        val targetCode = replacementTargetCode
        if (uri != null && targetCode != null) {
            scope.launch {
                status = "Importing replacement image for player $targetCode…"
                try {
                    val resized = withContext(Dispatchers.IO) {
                        val sourceBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                            BitmapFactory.decodeStream(stream)
                        } ?: error("Could not decode the selected PNG/JPG image.")
                        require(sourceBitmap.width > 0 && sourceBitmap.height > 0) { "Image dimensions are invalid." }
                        Bitmap.createScaledBitmap(sourceBitmap, 256, 256, true)
                    }
                    replacementBitmaps[targetCode] = resized
                    status = "Replacement preview ready for player $targetCode (256 × 256). Original CDF is unchanged; this is not exported yet."
                } catch (error: Exception) {
                    status = "Image import failed: ${error.message ?: "Unknown error"}"
                }
            }
        }
    }

    val currentIndex = index
    val matchingPortraits = remember(currentIndex, search) {
        currentIndex?.portraits
            ?.filter { search.isBlank() || it.playerCode.contains(search.trim()) }
            .orEmpty()
    }
    val pageSize = 20
    val pageCount = maxOf(1, (matchingPortraits.size + pageSize - 1) / pageSize)
    val safePage = currentPage.coerceIn(0, pageCount - 1)
    val pagePortraits = matchingPortraits.drop(safePage * pageSize).take(pageSize)

    LaunchedEffect(currentIndex, safePage, search, cdfBytes) {
        val source = cdfBytes
        if (currentIndex == null || source == null) {
            decodedPage = emptyList()
        } else {
            decodingPage = true
            decodedPage = emptyList()
            val decoded = withContext(Dispatchers.IO) {
                pagePortraits.map { record ->
                    try {
                        DecodedPortrait(record, PortraitTextureDecoder.decode(source, record))
                    } catch (e: Exception) {
                        DecodedPortrait(record, null, e.message ?: "Decode failed")
                    }
                }
            }
            decodedPage = decoded
            decodingPage = false
            status = "Page ${safePage + 1} preview decode complete. Original CDF remains unchanged."
        }
    }

    selectedPortrait?.let { selected ->
        selected.bitmap?.let { bitmap ->
            Dialog(onDismissRequest = { selectedPortrait = null }) {
                Surface(
                    color = NavyPanel,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("PORTRAIT PREVIEW", color = BlueAccent, style = MaterialTheme.typography.labelMedium)
                        val replacement = replacementBitmaps[selected.record.playerCode]
                        val displayedBitmap = replacement ?: bitmap
                        Image(
                            bitmap = displayedBitmap.asImageBitmap(),
                            contentDescription = if (replacement != null) "Updated portrait ${selected.record.playerCode}" else "Full portrait preview ${selected.record.playerCode}",
                            modifier = Modifier.fillMaxWidth().height(300.dp),
                            contentScale = ContentScale.Fit
                        )
                        Text("PLAYER CODE  ${selected.record.playerCode}", color = MainText, style = MaterialTheme.typography.titleMedium)
                        Text("RECORD  ${selected.record.recordIndex}", color = MutedText, style = MaterialTheme.typography.bodySmall)
                        if (replacement != null) {
                            Text("PORTRAIT UPDATED · REPLACEMENT ACTIVE", color = BlueAccent, style = MaterialTheme.typography.labelMedium)
                            Text("The gallery now displays your replacement image. It is staged in memory only.", color = MutedText, style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
                            onClick = {
                                replacementTargetCode = selected.record.playerCode
                                imagePicker.launch(arrayOf("image/png", "image/jpeg"))
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = BlueAccent)
                        ) { Text(if (replacement != null) "CHANGE REPLACEMENT IMAGE" else "IMPORT PNG / JPG") }
                        Button(
                            onClick = { selectedPortrait = null },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = BlueAccent)
                        ) { Text("CLOSE PREVIEW") }
                    }
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = BlueAccent,
            onPrimary = Color.White,
            background = AppBackground,
            surface = NavyPanel
        )
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = AppBackground) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("SAI2K", color = BlueAccent, style = MaterialTheme.typography.labelLarge)
                        Text("PORTRAIT EDITOR", color = MainText, style = MaterialTheme.typography.headlineSmall)
                    }
                    Surface(color = NavyPanelRaised, shape = RoundedCornerShape(50)) {
                        Text(
                            "BETA 1.1",
                            color = Color(0xFFB8D4FF),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }

                Text(
                    "NBA 2K20 MOBILE  •  PORTRAIT WORKSPACE",
                    color = MutedText,
                    style = MaterialTheme.typography.labelSmall
                )

                Column(
                    modifier = Modifier.fillMaxWidth().background(NavyPanel, RoundedCornerShape(22.dp)).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("01  /  SOURCE FILE", color = BlueAccent, style = MaterialTheme.typography.labelMedium)
                    Text("PORTRAIT.CDF", color = MainText, style = MaterialTheme.typography.titleLarge)
                    Text(cdfName, color = MutedText, style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = { picker.launch(arrayOf("*/*")) },
                        enabled = !scanning,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BlueAccent)
                    ) {
                        Text(if (scanning) "SCANNING CDF…" else "OPEN & SCAN PORTRAIT.CDF", color = Color.White)
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().background(NavyPanel, RoundedCornerShape(22.dp)).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("02  /  PORTRAIT DATABASE", color = BlueAccent, style = MaterialTheme.typography.labelMedium)
                    Text("Player code index", color = MainText, style = MaterialTheme.typography.titleLarge)
                    if (currentIndex == null) {
                        Text("Open a CDF file to scan its records and build a read-only player-code index.", color = MutedText)
                    } else {
                        Text(
                            "${currentIndex.recordsScanned} records scanned  •  ${currentIndex.metadataRecords} metadata  •  ${currentIndex.textureRecords} texture records",
                            color = MutedText,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "${currentIndex.portraits.size} player-code matches found",
                            color = MainText,
                            style = MaterialTheme.typography.titleMedium
                        )
                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it.filter(Char::isDigit).take(4); currentPage = 0 },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Search player code") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = MainText,
                                unfocusedTextColor = MainText,
                                focusedBorderColor = BlueAccent,
                                unfocusedBorderColor = MutedText,
                                focusedLabelColor = BlueAccent,
                                unfocusedLabelColor = MutedText,
                                cursorColor = BlueAccent
                            )
                        )
                        Text("Page ${safePage + 1} of $pageCount · ${pagePortraits.size} portraits", color = BlueAccent, style = MaterialTheme.typography.labelMedium)
                        if (matchingPortraits.isEmpty()) {
                            Text("No matching player codes.", color = MutedText)
                        } else {
                            if (decodingPage) {
                                Text("DECODING PAGE PREVIEWS…", color = BlueAccent, style = MaterialTheme.typography.labelSmall)
                            }
                            decodedPage.chunked(4).forEach { rowItems ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    rowItems.forEach { item ->
                                        val displayBitmap = replacementBitmaps[item.record.playerCode] ?: item.bitmap
                                        Column(
                                            modifier = Modifier.weight(1f)
                                                .background(NavyPanelRaised, RoundedCornerShape(12.dp))
                                                .clickable(enabled = displayBitmap != null) { selectedPortrait = item }
                                                .padding(6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            if (displayBitmap != null) {
                                                Image(
                                                    bitmap = displayBitmap.asImageBitmap(),
                                                    contentDescription = if (replacementBitmaps.containsKey(item.record.playerCode)) "Updated portrait ${item.record.playerCode}" else "Portrait ${item.record.playerCode}",
                                                    modifier = Modifier.fillMaxWidth().height(76.dp),
                                                    contentScale = ContentScale.Fit
                                                )
                                            } else {
                                                Box(
                                                    modifier = Modifier.fillMaxWidth().height(76.dp)
                                                        .background(AppBackground, RoundedCornerShape(8.dp)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text("ERROR", color = Color(0xFFFF8A8A), style = MaterialTheme.typography.labelSmall)
                                                }
                                            }
                                            Text(item.record.playerCode, color = MainText, style = MaterialTheme.typography.labelMedium)
                                            Text(if (replacementBitmaps.containsKey(item.record.playerCode)) "REPLACED" else "REC ${item.record.recordIndex}", color = if (replacementBitmaps.containsKey(item.record.playerCode)) BlueAccent else MutedText, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                            if (decodedPage.any { it.bitmap == null }) {
                                Text("Some previews could not be decoded. Check the record format before replacement/export is enabled.", color = Color(0xFFFFB4A9), style = MaterialTheme.typography.bodySmall)
                            }
                            if (currentIndex.portraits.size > matchingPortraits.size && search.isBlank()) {
                                Text("Browse 20 actual portrait previews per page.", color = MutedText, style = MaterialTheme.typography.bodySmall)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = { currentPage = (safePage - 1).coerceAtLeast(0) }, enabled = safePage > 0, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = NavyPanelRaised)) { Text("PREVIOUS") }
                                Button(onClick = { currentPage = (safePage + 1).coerceAtMost(pageCount - 1) }, enabled = safePage < pageCount - 1, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = BlueAccent)) { Text("NEXT") }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().background(NavyPanel, RoundedCornerShape(22.dp)).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("03  /  EXPORT", color = BlueAccent, style = MaterialTheme.typography.labelMedium)
                    Text("Export edited CDF", color = MainText, style = MaterialTheme.typography.titleLarge)
                    Text("Destination folder", color = MutedText, style = MaterialTheme.typography.labelSmall)
                    Text("/storage/emulated/0/Sai2kPortraitExport/", color = MainText, style = MaterialTheme.typography.bodySmall)
                    Text("Output filename", color = MutedText, style = MaterialTheme.typography.labelSmall)
                    Text("PORTRAIT.CDF_edited", color = MainText, style = MaterialTheme.typography.bodyMedium)
                    Button(
                        onClick = { exportFolderPicker.launch(null) },
                        enabled = !exporting,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = NavyPanelRaised)
                    ) {
                        Text(if (exportFolderUri == null) "CHOOSE EXPORT FOLDER" else "CHANGE EXPORT FOLDER")
                    }
                    Text(
                        if (exportFolderUri == null) "Choose or create the Sai2kPortraitExport folder in internal storage."
                        else "Export folder selected. Replacements staged: ${replacementBitmaps.size}",
                        color = MutedText,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        onClick = {
                            val source = cdfBytes
                            val sourceIndex = index
                            val destination = exportFolderUri
                            if (source == null || sourceIndex == null || destination == null || replacementBitmaps.isEmpty()) {
                                status = "Open a CDF, import at least one replacement, and choose an export folder."
                            } else {
                                scope.launch {
                                    exporting = true
                                    status = "Rebuilding CDF and validating replacement records…"
                                    try {
                                        val rebuilt = withContext(Dispatchers.IO) {
                                            CdfWriter.rebuild(source, sourceIndex, replacementBitmaps.toMap())
                                        }
                                        withContext(Dispatchers.IO) {
                                            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                                                destination,
                                                DocumentsContract.getTreeDocumentId(destination)
                                            )
                                            context.contentResolver.query(
                                                childrenUri,
                                                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                                                null, null, null
                                            )?.use { cursor ->
                                                val idColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                                                val nameColumn = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                                                while (cursor.moveToNext()) {
                                                    if (cursor.getString(nameColumn) == "PORTRAIT.CDF_edited") {
                                                        val existing = DocumentsContract.buildDocumentUriUsingTree(destination, cursor.getString(idColumn))
                                                        DocumentsContract.deleteDocument(context.contentResolver, existing)
                                                        break
                                                    }
                                                }
                                            }
                                            val fileUri = DocumentsContract.createDocument(
                                                context.contentResolver,
                                                destination,
                                                "application/octet-stream",
                                                "PORTRAIT.CDF_edited"
                                            ) ?: error("Android could not create the output file.")
                                            context.contentResolver.openOutputStream(fileUri, "w")?.use { it.write(rebuilt) }
                                                ?: error("Android could not write the output file.")
                                        }
                                        status = "EXPORT SUCCESS · PORTRAIT.CDF_edited saved. Original CDF remains untouched."
                                    } catch (error: Exception) {
                                        status = "Export stopped safely: ${error.message ?: "Unknown error"}. Original CDF remains untouched."
                                    } finally {
                                        exporting = false
                                    }
                                }
                            }
                        },
                        enabled = !exporting && cdfBytes != null && index != null && exportFolderUri != null && replacementBitmaps.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = BlueAccent)
                    ) {
                        Text(if (exporting) "REBUILDING & EXPORTING…" else "EXPORT EDITED CDF")
                    }
                    Text(
                        "The app rebuilds a copy, validates its record structure and replacement previews, then saves PORTRAIT.CDF_edited. The source file is never overwritten.",
                        color = MutedText,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth().background(NavyPanel, RoundedCornerShape(22.dp)).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("CREDITS & OWNERSHIP", color = BlueAccent, style = MaterialTheme.typography.labelMedium)
                    Text("SAI2K", color = MainText, style = MaterialTheme.typography.titleLarge)
                    Text("SAI2K PORTRAIT EDITOR", color = BlueAccent, style = MaterialTheme.typography.labelMedium)
                    Text(
                        "Created and maintained by SAI2K. Please do not steal, rebrand, or claim this application as your own work. If you share or redistribute it, keep the original SAI2K credits and give proper credit to the creator.",
                        color = MutedText,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "NBA 2K20 Mobile is a third-party game. This fan-made tool is not affiliated with or endorsed by 2K.",
                        color = MutedText,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = NavyPanelRaised,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("CURRENT STATUS", color = BlueAccent, style = MaterialTheme.typography.labelSmall)
                        Text(status, color = MainText, style = MaterialTheme.typography.bodySmall)
                    }
                }

                Text(
                    "Replacement previews are kept in memory until export. Choose the export folder before rebuilding.",
                    color = MutedText,
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

