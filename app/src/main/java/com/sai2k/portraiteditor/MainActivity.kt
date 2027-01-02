// Build retry marker: keep source behavior unchanged.
package com.sai2k.portraiteditor

import android.net.Uri
import android.provider.DocumentsContract
import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import java.security.MessageDigest
import java.security.DigestOutputStream
import java.io.File
import java.io.FileOutputStream

private data class ReplacementHistoryEntry(
    val playerCode: String,
    val before: Bitmap?,
    val after: Bitmap
)

private val AppBackground = Color(0xFF070B13)
private val NavyPanel = Color(0xFF101A2A)
private val NavyPanelRaised = Color(0xFF15243A)
private val BlueAccent = Color(0xFF438BFF)
private val MainText = Color(0xFFF4F7FC)
private val MutedText = Color(0xFF8998AC)

private fun createProcessedReplacement(source: Bitmap, fitMode: String, quality: String): Bitmap {
    val output = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val sourceWidth = source.width.toFloat()
    val sourceHeight = source.height.toFloat()
    val scale = when (fitMode) {
        "Fit" -> minOf(256f / sourceWidth, 256f / sourceHeight)
        "Crop" -> maxOf(256f / sourceWidth, 256f / sourceHeight)
        else -> 256f / sourceWidth
    }
    val drawWidth = if (fitMode == "Stretch") 256f else sourceWidth * scale
    val drawHeight = if (fitMode == "Stretch") 256f else sourceHeight * scale
    val left = (256f - drawWidth) / 2f
    val top = (256f - drawHeight) / 2f
    canvas.drawBitmap(source, null, RectF(left, top, left + drawWidth, top + drawHeight), paint)

    val strength = when (quality) {
        "480p" -> 0.0f
        "720p" -> 0.10f
        else -> 0.20f
    }
    if (strength > 0f) {
        val pixels = IntArray(256 * 256)
        output.getPixels(pixels, 0, 256, 0, 0, 256, 256)
        val original = pixels.copyOf()
        for (y in 1 until 255) {
            for (x in 1 until 255) {
                val i = y * 256 + x
                val center = original[i]
                val neighbors = intArrayOf(original[i - 1], original[i + 1], original[i - 256], original[i + 256])
                fun channel(shift: Int): Int {
                    val c = (center shr shift) and 0xFF
                    val average = neighbors.sumOf { (it shr shift) and 0xFF } / 4
                    return (c + ((c - average) * strength)).toInt().coerceIn(0, 255)
                }
                val a = (center ushr 24) and 0xFF
                pixels[i] = (a shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
            }
        }
        output.setPixels(pixels, 0, 256, 0, 0, 256, 256)
    }
    if (source !== output && !source.isRecycled) source.recycle()
    return output
}

private fun createImageInFolder(
    context: android.content.Context,
    treeUri: Uri,
    fileName: String,
    mimeType: String,
    bitmap: Bitmap,
    format: Bitmap.CompressFormat,
    quality: Int
) {
    val rootId = DocumentsContract.getTreeDocumentId(treeUri)
    val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)
    val outputUri = DocumentsContract.createDocument(context.contentResolver, parentUri, mimeType, fileName)
        ?: error("Could not create the image in the selected export folder.")
    context.contentResolver.openOutputStream(outputUri, "w")?.use { output ->
        require(bitmap.compress(format, quality, output)) { "Image encoding failed." }
        output.flush()
    } ?: error("Could not open the new image file.")
}

private class CountingOutputStream(output: java.io.OutputStream) : java.io.FilterOutputStream(output) {
    var bytesWritten: Long = 0
        private set

    override fun write(value: Int) {
        out.write(value)
        bytesWritten++
    }

    override fun write(buffer: ByteArray, offset: Int, length: Int) {
        out.write(buffer, offset, length)
        bytesWritten += length.toLong()
    }
}

// Display file sizes with binary B / KB / MB / GB units.
private fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(java.util.Locale.US, "%.2f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(java.util.Locale.US, "%.2f MB", mb)
    return String.format(java.util.Locale.US, "%.2f GB", mb / 1024.0)
}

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
    var sortBy by remember { mutableStateOf("Player Code ↑") }
    var showSortOptions by remember { mutableStateOf(false) }
    var currentPage by remember { mutableIntStateOf(0) }
    var index by remember { mutableStateOf<CdfIndex?>(null) }
    var cdfFile by remember { mutableStateOf<File?>(null) }
    var decodedPage by remember { mutableStateOf<List<DecodedPortrait>>(emptyList()) }
    var decodingPage by remember { mutableStateOf(false) }
    var selectedPortrait by remember { mutableStateOf<DecodedPortrait?>(null) }
    var scanning by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var pendingPngExport by remember { mutableStateOf<Bitmap?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showExportConfirm by remember { mutableStateOf(false) }
    var showReplaceConfirm by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val settingsPrefs = remember { context.getSharedPreferences("sai2k_settings", android.content.Context.MODE_PRIVATE) }
    var selectedTheme by remember { mutableStateOf(settingsPrefs.getString("appearance_theme", "Dark") ?: "Dark") }
    var replacementQuality by remember { mutableStateOf(settingsPrefs.getString("replacement_quality", "1080p") ?: "1080p") }
    var imageFit by remember { mutableStateOf(settingsPrefs.getString("image_fit", "Crop") ?: "Crop") }
    var exportFormat by remember { mutableStateOf(settingsPrefs.getString("export_format", "PNG") ?: "PNG") }
    var jpgQuality by remember { mutableIntStateOf(settingsPrefs.getInt("jpg_quality", 95)) }
    var confirmExport by remember { mutableStateOf(settingsPrefs.getBoolean("confirm_export", true)) }
    var confirmReplace by remember { mutableStateOf(settingsPrefs.getBoolean("confirm_replace", true)) }
    var defaultImageFolder by remember { mutableStateOf(settingsPrefs.getString("default_image_folder", null)) }
    var defaultImageFolderLabel by remember { mutableStateOf(settingsPrefs.getString("default_image_folder_label", "Android Files save dialog") ?: "Android Files save dialog") }
    val themeBackground = when (selectedTheme) {
        "White" -> Color(0xFFF4F6FA)
        "Blue" -> Color(0xFF071426)
        "Navy Blue" -> Color(0xFF07111F)
        "Purple" -> Color(0xFF160F24)
        "Red" -> Color(0xFF1D0B10)
        "AMOLED Black" -> Color.Black
        "Sunset Orange" -> Color(0xFF1C120D)
        "Emerald Green" -> Color(0xFF071A15)
        "Rose Pink" -> Color(0xFF1B1018)
        "Toxic Slime" -> Color(0xFF0C1608)
        "Holographic" -> Color(0xFF10101C)
        "Nebula" -> Color(0xFF100D24)
        "Glitch Matrix" -> Color(0xFF07140D)
        "Sakura Night" -> Color(0xFF211321)
        "Lava Core" -> Color(0xFF1C1009)
        "Digital Ice" -> Color(0xFF0B1B22)
        "Stealth Ops" -> Color(0xFF171B12)
        "Electric Lemon" -> Color(0xFF191B08)
        "Aurora Borealis" -> Color(0xFF081C20)
        else -> AppBackground
    }
    val themePanel = when (selectedTheme) {
        "White" -> Color.White
        "Blue" -> Color(0xFF0D2340)
        "Navy Blue" -> Color(0xFF101F33)
        "Purple" -> Color(0xFF251735)
        "Red" -> Color(0xFF30151B)
        "AMOLED Black" -> Color(0xFF080808)
        "Sunset Orange" -> Color(0xFF2B1B12)
        "Emerald Green" -> Color(0xFF102A21)
        "Rose Pink" -> Color(0xFF2B1925)
        "Toxic Slime" -> Color(0xFF17250D)
        "Holographic" -> Color(0xFF1C1B2C)
        "Nebula" -> Color(0xFF21183D)
        "Glitch Matrix" -> Color(0xFF102719)
        "Sakura Night" -> Color(0xFF382039)
        "Lava Core" -> Color(0xFF321B0E)
        "Digital Ice" -> Color(0xFF122D38)
        "Stealth Ops" -> Color(0xFF293021)
        "Electric Lemon" -> Color(0xFF30320E)
        "Aurora Borealis" -> Color(0xFF10353A)
        else -> NavyPanel
    }
    val themeRaised = when (selectedTheme) {
        "White" -> Color(0xFFE8EDF5)
        "Blue" -> Color(0xFF14345B)
        "Navy Blue" -> Color(0xFF19304B)
        "Purple" -> Color(0xFF38234D)
        "Red" -> Color(0xFF482029)
        "AMOLED Black" -> Color(0xFF141414)
        "Sunset Orange" -> Color(0xFF43291A)
        "Emerald Green" -> Color(0xFF194033)
        "Rose Pink" -> Color(0xFF43263A)
        "Toxic Slime" -> Color(0xFF263A12)
        "Holographic" -> Color(0xFF30253D)
        "Nebula" -> Color(0xFF35275A)
        "Glitch Matrix" -> Color(0xFF19452A)
        "Sakura Night" -> Color(0xFF56304F)
        "Lava Core" -> Color(0xFF512713)
        "Digital Ice" -> Color(0xFF1B4655)
        "Stealth Ops" -> Color(0xFF3C472D)
        "Electric Lemon" -> Color(0xFF4B4D16)
        "Aurora Borealis" -> Color(0xFF1B5054)
        else -> NavyPanelRaised
    }
    val themeAccent = when (selectedTheme) {
        "White" -> Color(0xFF2563EB)
        "Blue" -> Color(0xFF55A2FF)
        "Navy Blue" -> Color(0xFF6EA8FF)
        "Purple" -> Color(0xFFB58AFF)
        "Red" -> Color(0xFFFF6878)
        "AMOLED Black" -> Color(0xFF8AB4FF)
        "Sunset Orange" -> Color(0xFFFFA45B)
        "Emerald Green" -> Color(0xFF55D6A5)
        "Rose Pink" -> Color(0xFFFF8FC7)
        "Toxic Slime" -> Color(0xFFB7F34A)
        "Holographic" -> Color(0xFF62E8F5)
        "Nebula" -> Color(0xFFB69CFF)
        "Glitch Matrix" -> Color(0xFF5CFF91)
        "Sakura Night" -> Color(0xFFFFA9D6)
        "Lava Core" -> Color(0xFFFF9B45)
        "Digital Ice" -> Color(0xFF79E5FF)
        "Stealth Ops" -> Color(0xFFB4C77A)
        "Electric Lemon" -> Color(0xFFE9F34B)
        "Aurora Borealis" -> Color(0xFF63E8B7)
        else -> BlueAccent
    }
    val themeText = if (selectedTheme == "White") Color(0xFF111827) else MainText
    val themeMuted = if (selectedTheme == "White") Color(0xFF64748B) else MutedText
    LaunchedEffect(selectedTheme, replacementQuality, imageFit, exportFormat, jpgQuality, confirmExport, confirmReplace, defaultImageFolder, defaultImageFolderLabel) {
        settingsPrefs.edit()
            .putString("appearance_theme", selectedTheme)
            .putString("replacement_quality", replacementQuality)
            .putString("image_fit", imageFit)
            .putString("export_format", exportFormat)
            .putInt("jpg_quality", jpgQuality)
            .putBoolean("confirm_export", confirmExport)
            .putBoolean("confirm_replace", confirmReplace)
            .putString("default_image_folder", defaultImageFolder)
            .putString("default_image_folder_label", defaultImageFolderLabel)
            .apply()
    }
    var replacementTargetCode by rememberSaveable { mutableStateOf<String?>(null) }
    val replacementBitmaps = remember { mutableStateMapOf<String, Bitmap>() }
    val undoHistory = remember { mutableStateListOf<ReplacementHistoryEntry>() }
    val redoHistory = remember { mutableStateListOf<ReplacementHistoryEntry>() }
    val scope = rememberCoroutineScope()


    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                defaultImageFolder = uri.toString()
                defaultImageFolderLabel = DocumentsContract.getTreeDocumentId(uri).substringAfterLast(':').ifBlank { "Selected folder" }
                status = "Default image export folder updated."
            } catch (error: Exception) {
                status = "Could not save folder permission: ${error.message ?: "Unknown error"}"
            }
        }
    }

    val saveCdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { destinationUri: Uri? ->
        if (destinationUri == null) {
            status = "Save cancelled. No output file was created."
        } else {
            val source = cdfFile
            val sourceIndex = index
            val stagedReplacements = replacementBitmaps.toMap()
            if (source == null || sourceIndex == null || stagedReplacements.isEmpty()) {
                status = "Open a CDF and import at least one replacement first."
            } else {
                scope.launch {
                    exporting = true
                    status = "Rebuilding CDF and saving to the selected location…"
                    try {
                        withContext(Dispatchers.IO) {
                            val expectedBytes = source.length()
                            require(expectedBytes > 0L) { "The selected source CDF is empty." }

                            // Build and validate the complete CDF in app-private temporary
                            // storage first. Never stream a half-built CDF straight into
                            // Android Files: a late compression/record error can otherwise
                            // leave a misleading 0 B or partial 8 MB output behind.
                            val stagedFile = File(context.cacheDir, "portrait_export_${System.currentTimeMillis()}.cdf")
                            try {
                                val writeDigest = MessageDigest.getInstance("SHA-256")
                                val stagedBytes = FileOutputStream(stagedFile).use { output ->
                                    val countedOutput = CountingOutputStream(output)
                                    val checkedOutput = DigestOutputStream(countedOutput, writeDigest)
                                    CdfWriter.writeTo(source, sourceIndex, stagedReplacements, checkedOutput)
                                    checkedOutput.flush()
                                    countedOutput.bytesWritten
                                }
                                require(stagedBytes > 0L && stagedFile.length() == stagedBytes) {
                                    "Temporary CDF build is incomplete: ${stagedFile.length()} bytes were written."
                                }
                                require(stagedBytes == expectedBytes) {
                                    "CDF rebuild size mismatch: wrote $stagedBytes bytes, expected $expectedBytes bytes. No incomplete file was exported."
                                }

                                // Only copy a fully-built file to the user-selected document.
                                context.contentResolver.openOutputStream(destinationUri, "wt")?.use { output ->
                                    stagedFile.inputStream().use { input -> input.copyTo(output, 64 * 1024) }
                                    output.flush()
                                } ?: error("Android Files could not open the selected destination.")

                                // Verify the actual document, not just the temporary file.
                                val savedDigest = MessageDigest.getInstance("SHA-256")
                                var savedBytes = 0L
                                context.contentResolver.openInputStream(destinationUri)?.use { input ->
                                    val buffer = ByteArray(64 * 1024)
                                    while (true) {
                                        val count = input.read(buffer)
                                        if (count < 0) break
                                        if (count > 0) {
                                            savedDigest.update(buffer, 0, count)
                                            savedBytes += count.toLong()
                                        }
                                    }
                                } ?: error("Could not reopen the saved CDF for verification.")

                                require(savedBytes == stagedBytes) {
                                    "Saved CDF is incomplete: Android Files returned $savedBytes bytes, expected $stagedBytes bytes."
                                }
                                require(writeDigest.digest().contentEquals(savedDigest.digest())) {
                                    "Saved file verification failed: the saved document does not match the rebuilt CDF."
                                }
                            } finally {
                                stagedFile.delete()
                            }
                        }
                        status = "PORTRAIT.CDF SAVED · VERIFIED · ${formatFileSize(source.length())}"
                    } catch (error: Exception) {
                        status = "Save failed: ${error.message ?: "Unknown error"}. Original CDF remains untouched."
                    } finally {
                        exporting = false
                    }
                }
            }
        }
    }

    val savePngLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png")
    ) { destinationUri: Uri? ->
        val bitmapToSave = pendingPngExport
        pendingPngExport = null
        if (destinationUri == null) {
            status = "PNG export cancelled."
        } else if (bitmapToSave == null) {
            status = "PNG export unavailable. Reopen the portrait preview and try again."
        } else {
            scope.launch {
                exporting = true
                status = "Saving portrait PNG to the selected location…"
                try {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(destinationUri, "w")?.use { output ->
                            val saved = bitmapToSave.compress(Bitmap.CompressFormat.PNG, 100, output)
                            require(saved) { "Android could not encode the portrait as PNG." }
                            output.flush()
                        } ?: error("Android Files could not open the selected destination.")
                    }
                    status = "PORTRAIT PNG SAVED"
                } catch (error: Exception) {
                    status = "PNG export failed: ${error.message ?: "Unknown error"}"
                } finally {
                    exporting = false
                }
            }
        }
    }

    val saveJpgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/jpeg")
    ) { destinationUri: Uri? ->
        val bitmapToSave = pendingPngExport
        pendingPngExport = null
        if (destinationUri == null) {
            status = "JPG export cancelled."
        } else if (bitmapToSave == null) {
            status = "JPG export unavailable. Reopen the portrait preview and try again."
        } else {
            scope.launch {
                exporting = true
                status = "Saving portrait JPG to the selected location…"
                try {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(destinationUri, "w")?.use { output ->
                            val saved = bitmapToSave.compress(Bitmap.CompressFormat.JPEG, jpgQuality, output)
                            require(saved) { "Android could not encode the portrait as JPG." }
                            output.flush()
                        } ?: error("Android Files could not open the selected destination.")
                    }
                    status = "PORTRAIT JPG SAVED"
                } catch (error: Exception) {
                    status = "JPG export failed: ${error.message ?: "Unknown error"}"
                } finally {
                    exporting = false
                }
            }
        }
    }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                scanning = true
                // Drop all state tied to the previous CDF before loading another file.
                selectedPortrait = null
                decodedPage.forEach { item ->
                    item.bitmap?.takeIf { !it.isRecycled }?.recycle()
                }
                decodedPage = emptyList()
                replacementBitmaps.values.forEach { bitmap ->
                    if (!bitmap.isRecycled) bitmap.recycle()
                }
                replacementBitmaps.clear()
                (undoHistory + redoHistory).forEach { entry ->
                    entry.before?.takeIf { !it.isRecycled }?.recycle()
                    entry.after.takeIf { !it.isRecycled }?.recycle()
                }
                undoHistory.clear()
                redoHistory.clear()
                index = null
                cdfFile = null
                search = ""
                currentPage = 0
                cdfName = uri.lastPathSegment ?: "PORTRAIT.CDF selected"
                status = "Reading and validating CDF records. Please wait…"
                try {
                    val result = withContext(Dispatchers.IO) {
                        val cached = File(context.cacheDir, "sai2k_portrait_source.cdf")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(cached).use { output -> input.copyTo(output, 64 * 1024) }
                        } ?: error("Android could not open the selected file.")
                        CdfReader.scan(cached) to cached
                    }
                    index = result.first
                    cdfFile = result.second
                    status = "Read-only scan complete. Loading portrait previews…"
                } catch (error: Exception) {
                    status = "Scan stopped safely: ${error.message ?: "Unknown error"}. Original CDF was not modified."
                } finally {
                    scanning = false
                }
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        // Keep the proven document-picker flow from the last working APK.
        val targetCode = replacementTargetCode ?: selectedPortrait?.record?.playerCode
        if (uri == null) {
            status = "Image import cancelled."
        } else if (targetCode == null) {
            status = "Import target was lost. Reopen the portrait preview and try again."
        } else {
            scope.launch {
                status = "Importing replacement image for player $targetCode…"
                try {
                    val resized = withContext(Dispatchers.IO) {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        context.contentResolver.openInputStream(uri)?.use { stream ->
                            BitmapFactory.decodeStream(stream, null, bounds)
                        } ?: error("Could not read the selected PNG/JPG image.")
                        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Image dimensions are invalid or unsupported." }
                        var sampleSize = 1
                        while (maxOf(bounds.outWidth, bounds.outHeight) / sampleSize > 2048) {
                            sampleSize *= 2
                        }
                        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                        val sourceBitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                            BitmapFactory.decodeStream(stream, null, options)
                        } ?: error("Could not decode the selected PNG/JPG image.")
                        require(sourceBitmap.width > 0 && sourceBitmap.height > 0) { "Image dimensions are invalid." }
                        createProcessedReplacement(sourceBitmap, imageFit, replacementQuality)
                    }
                    val previous = replacementBitmaps[targetCode]?.copy(Bitmap.Config.ARGB_8888, false)
                    val next = resized.copy(Bitmap.Config.ARGB_8888, false)
                    undoHistory.add(ReplacementHistoryEntry(targetCode, previous, next))
                    if (undoHistory.size > 30) {
                        undoHistory.removeAt(0).let { it.before?.recycle(); it.after.recycle() }
                    }
                    redoHistory.forEach { it.before?.recycle(); it.after.recycle() }
                    redoHistory.clear()
                    replacementBitmaps[targetCode] = resized
                    decodedPage.firstOrNull { it.record.playerCode == targetCode }?.let {
                        selectedPortrait = it
                    }
                    replacementTargetCode = null
                    status = "Replacement preview ready for player $targetCode (256 × 256 · $imageFit · $replacementQuality filter). BEFORE / AFTER comparison is active."
                } catch (error: Exception) {
                    status = "Image import failed: ${error.message ?: "Unknown error"}"
                }
            }
        }
    }

    val currentIndex = index
    val matchingPortraits = remember(currentIndex, search, sortBy) {
        val filtered = currentIndex?.portraits
            ?.filter { search.isBlank() || it.playerCode.contains(search.trim()) }
            .orEmpty()
        when (sortBy) {
            "Player Code ↓" -> filtered.sortedByDescending { it.playerCode.toIntOrNull() ?: Int.MAX_VALUE }
            "Record Number ↑" -> filtered.sortedBy { it.recordIndex }
            "Record Number ↓" -> filtered.sortedByDescending { it.recordIndex }
            else -> filtered.sortedBy { it.playerCode.toIntOrNull() ?: Int.MAX_VALUE }
        }
    }
    val pageSize = 20
    val pageCount = maxOf(1, (matchingPortraits.size + pageSize - 1) / pageSize)
    val safePage = currentPage.coerceIn(0, pageCount - 1)
    val pagePortraits = matchingPortraits.drop(safePage * pageSize).take(pageSize)

    LaunchedEffect(currentIndex, safePage, search, sortBy, cdfFile) {
        selectedPortrait = null
        decodedPage.forEach { item ->
            item.bitmap?.takeIf { !it.isRecycled }?.recycle()
        }
        decodedPage = emptyList()
        val source = cdfFile
        if (currentIndex == null || source == null) {
            decodingPage = false
        } else {
            decodingPage = true
            try {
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
                // Android may recreate the Activity while its document picker is open.
                // Restore the imported player's preview after the page is decoded again.
                replacementTargetCode?.let { pendingCode ->
                    decoded.firstOrNull { it.record.playerCode == pendingCode }?.let { restored ->
                        // Keep the pending target until the picker callback finishes.
                        // The callback clears it only after the replacement bitmap is staged.
                        selectedPortrait = restored
                    }
                }
                status = "Page ${safePage + 1} preview decode complete. Original CDF remains unchanged."
            } finally {
                decodingPage = false
            }
        }
    }

    selectedPortrait?.let { selected ->
        selected.bitmap?.let { bitmap ->
            Dialog(onDismissRequest = { selectedPortrait = null }) {
                Surface(
                    color = themePanel,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 600.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("PORTRAIT PREVIEW", color = themeAccent, style = MaterialTheme.typography.labelMedium)
                        val replacement = replacementBitmaps[selected.record.playerCode]
                        if (replacement != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("BEFORE", color = themeMuted, style = MaterialTheme.typography.labelMedium)
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = "Original portrait ${selected.record.playerCode}",
                                        modifier = Modifier.fillMaxWidth().height(170.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("AFTER", color = themeAccent, style = MaterialTheme.typography.labelMedium)
                                    Image(
                                        bitmap = replacement.asImageBitmap(),
                                        contentDescription = "Replacement portrait ${selected.record.playerCode}",
                                        modifier = Modifier.fillMaxWidth().height(170.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                }
                            }
                        } else {
                            Image(
                                bitmap = bitmap.asImageBitmap(),
                                contentDescription = "Full portrait preview ${selected.record.playerCode}",
                                modifier = Modifier.fillMaxWidth().height(300.dp),
                                contentScale = ContentScale.Fit
                            )
                        }
                        Text("PLAYER CODE  ${selected.record.playerCode}", color = themeText, style = MaterialTheme.typography.titleMedium)
                        Text("RECORD  ${selected.record.recordIndex}", color = themeMuted, style = MaterialTheme.typography.bodySmall)
                        Column(
                            modifier = Modifier.fillMaxWidth().background(themeRaised, RoundedCornerShape(14.dp)).padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("IMAGE INFO", color = themeAccent, style = MaterialTheme.typography.labelMedium)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Preview dimensions", color = themeMuted, style = MaterialTheme.typography.bodySmall); Text("256 × 256 px", color = themeText, style = MaterialTheme.typography.bodySmall) }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Bitmap format", color = themeMuted, style = MaterialTheme.typography.bodySmall); Text("ARGB_8888", color = themeText, style = MaterialTheme.typography.bodySmall) }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Decoded bitmap size", color = themeMuted, style = MaterialTheme.typography.bodySmall); Text("${bitmap.byteCount / 1024} KB", color = themeText, style = MaterialTheme.typography.bodySmall) }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("CDF texture size", color = themeMuted, style = MaterialTheme.typography.bodySmall); Text("${selected.record.unpackedSize} bytes", color = themeText, style = MaterialTheme.typography.bodySmall) }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Compressed record data", color = themeMuted, style = MaterialTheme.typography.bodySmall); Text("${(selected.record.recordSize - 16).coerceAtLeast(0)} bytes", color = themeText, style = MaterialTheme.typography.bodySmall) }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Mipmap chain", color = themeMuted, style = MaterialTheme.typography.bodySmall); Text("9 levels", color = themeText, style = MaterialTheme.typography.bodySmall) }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text("Portrait status", color = themeMuted, style = MaterialTheme.typography.bodySmall); Text(if (replacement != null) "REPLACED" else "ORIGINAL", color = themeAccent, style = MaterialTheme.typography.bodySmall) }
                            Button(onClick = {
                                val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Player Code", selected.record.playerCode))
                                status = "Player code ${selected.record.playerCode} copied."
                            }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = themeAccent)) { Text("COPY PLAYER CODE") }
                        }
                        if (replacement != null) {
                            Text("PORTRAIT UPDATED · REPLACEMENT ACTIVE", color = themeAccent, style = MaterialTheme.typography.labelMedium)
                            Text("The gallery now displays your replacement image. It is staged in memory only.", color = themeMuted, style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
                            onClick = {
                                replacementTargetCode = selected.record.playerCode
                                if (confirmReplace) {
                                    showReplaceConfirm = true
                                } else {
                                    imagePicker.launch(arrayOf("image/png", "image/jpeg"))
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = themeAccent)
                        ) { Text(if (replacement != null) "CHANGE REPLACEMENT IMAGE" else "IMPORT PNG / JPG") }
                        Button(
                            onClick = {
                                val bitmapToSave = replacementBitmaps[selected.record.playerCode] ?: bitmap
                                pendingPngExport = bitmapToSave
                                if (confirmExport) {
                                    showExportConfirm = true
                                } else {
                                    val folder = defaultImageFolder?.let(Uri::parse)
                                    if (folder != null) {
                                        scope.launch {
                                            exporting = true
                                            try {
                                                withContext(Dispatchers.IO) {
                                                    if (exportFormat == "JPG") createImageInFolder(context, folder, "PORTRAIT_${selected.record.playerCode}.jpg", "image/jpeg", bitmapToSave, Bitmap.CompressFormat.JPEG, jpgQuality)
                                                    else createImageInFolder(context, folder, "PORTRAIT_${selected.record.playerCode}.png", "image/png", bitmapToSave, Bitmap.CompressFormat.PNG, 100)
                                                }
                                                status = "PORTRAIT ${exportFormat} SAVED TO DEFAULT FOLDER"
                                            } catch (error: Exception) {
                                                status = "Image export failed: ${error.message ?: "Unknown error"}"
                                            } finally { exporting = false }
                                        }
                                    } else if (exportFormat == "JPG") saveJpgLauncher.launch("PORTRAIT_${selected.record.playerCode}.jpg")
                                    else savePngLauncher.launch("PORTRAIT_${selected.record.playerCode}.png")
                                }
                            },
                            enabled = !exporting,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = themeRaised)
                        ) { Text("EXPORT PNG") }
                        Button(
                            onClick = { selectedPortrait = null },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = themeAccent)
                        ) { Text("CLOSE PREVIEW") }
                    }
                }
            }
        }
    }

    if (showExportConfirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showExportConfirm = false; pendingPngExport = null },
            title = { Text("Confirm Export") },
            text = { Text("Export the selected portrait as $exportFormat?") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    showExportConfirm = false
                    val code = selectedPortrait?.record?.playerCode ?: "portrait"
                    val bitmap = pendingPngExport
                    val folder = defaultImageFolder?.let(Uri::parse)
                    if (folder != null && bitmap != null) {
                        scope.launch {
                            exporting = true
                            try {
                                withContext(Dispatchers.IO) {
                                    if (exportFormat == "JPG") createImageInFolder(context, folder, "PORTRAIT_${code}.jpg", "image/jpeg", bitmap, Bitmap.CompressFormat.JPEG, jpgQuality)
                                    else createImageInFolder(context, folder, "PORTRAIT_${code}.png", "image/png", bitmap, Bitmap.CompressFormat.PNG, 100)
                                }
                                status = "PORTRAIT ${exportFormat} SAVED TO DEFAULT FOLDER"
                            } catch (error: Exception) {
                                status = "Image export failed: ${error.message ?: "Unknown error"}"
                            } finally { exporting = false; pendingPngExport = null }
                        }
                    } else if (exportFormat == "JPG") saveJpgLauncher.launch("PORTRAIT_${code}.jpg")
                    else savePngLauncher.launch("PORTRAIT_${code}.png")
                }) { Text("CONTINUE") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showExportConfirm = false; pendingPngExport = null }) { Text("CANCEL") }
            }
        )
    }

    if (showReplaceConfirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showReplaceConfirm = false },
            title = { Text("Confirm Replacement") },
            text = { Text("Choose a PNG or JPG image to replace this player's portrait?") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    showReplaceConfirm = false
                    imagePicker.launch(arrayOf("image/png", "image/jpeg"))
                }) { Text("CONTINUE") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showReplaceConfirm = false }) { Text("CANCEL") }
            }
        )
    }

    if (showSettings) {
        Dialog(onDismissRequest = { showSettings = false }) {
            Surface(
                color = themePanel,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.heightIn(max = 650.dp).verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text("SETTINGS", color = themeText, style = MaterialTheme.typography.titleLarge)
                    Text("GENERAL", color = themeAccent, style = MaterialTheme.typography.labelMedium)
                    Text("ABOUT SAI2K", color = themeText, style = MaterialTheme.typography.titleMedium)
                    Text("SAI2K PORTRAIT EDITOR", color = themeMuted, style = MaterialTheme.typography.bodySmall)
                    Text("CREDITS", color = themeText, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Created and maintained by SAI2K. Please do not steal, rebrand, or claim this application as your own work. If you share or redistribute it, keep the original SAI2K credits and give proper credit to the creator.",
                        color = themeMuted, style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        "NBA 2K20 Mobile is a third-party game. This fan-made tool is not affiliated with or endorsed by 2K.",
                        color = themeMuted, style = MaterialTheme.typography.bodySmall
                    )
                    Text("APPEARANCE", color = themeAccent, style = MaterialTheme.typography.labelMedium)
                    Text("Choose app theme", color = themeText, style = MaterialTheme.typography.bodyMedium)
                    listOf("Blue", "Dark", "White", "Navy Blue", "Purple", "Red", "AMOLED Black", "Sunset Orange", "Emerald Green", "Rose Pink", "Toxic Slime", "Holographic", "Nebula", "Glitch Matrix", "Sakura Night", "Lava Core", "Digital Ice", "Stealth Ops", "Electric Lemon", "Aurora Borealis").chunked(2).forEach { themeRow ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            themeRow.forEach { option ->
                                Button(
                                    onClick = { selectedTheme = option },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = if (selectedTheme == option) themeAccent else themeRaised)
                                ) {
                                    Text(
                                        if (selectedTheme == option) "✓ $option" else option,
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                            repeat(2 - themeRow.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Text("Current theme: $selectedTheme", color = themeMuted, style = MaterialTheme.typography.bodySmall)
                    Text("IMAGE PROCESSING", color = themeAccent, style = MaterialTheme.typography.labelMedium)
                    Text("PNG Replacement Quality Filter", color = themeText, style = MaterialTheme.typography.bodyMedium)
                    Text("Controls sharpening strength only. CDF portraits remain 256 × 256.", color = themeMuted, style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("480p", "720p", "1080p").forEach { option ->
                            Button(onClick = { replacementQuality = option }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = if (replacementQuality == option) themeAccent else themeRaised)) {
                                Text(option, color = Color.White, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Text("Image Fit", color = themeText, style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Crop", "Fit", "Stretch").forEach { option ->
                            Button(onClick = { imageFit = option }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = if (imageFit == option) themeAccent else themeRaised)) {
                                Text(option, color = Color.White, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Text("EXPORT SETTINGS", color = themeAccent, style = MaterialTheme.typography.labelMedium)
                    Text("Default Export Format", color = themeText, style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("PNG", "JPG").forEach { option ->
                            Button(onClick = { exportFormat = option }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = if (exportFormat == option) themeAccent else themeRaised)) {
                                Text(option, color = Color.White)
                            }
                        }
                    }
                    Text("JPG Quality: $jpgQuality%", color = themeText, style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(80, 90, 95, 100).forEach { option ->
                            Button(onClick = { jpgQuality = option }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = if (jpgQuality == option) themeAccent else themeRaised)) {
                                Text("$option", color = Color.White, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Text("DEFAULT IMAGE EXPORT FOLDER", color = themeAccent, style = MaterialTheme.typography.labelMedium)
                    Text(defaultImageFolderLabel, color = themeMuted, style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { folderPicker.launch(defaultImageFolder?.let(Uri::parse)) }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = themeAccent)) {
                            Text("CHOOSE FOLDER", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                        Button(onClick = {
                            defaultImageFolder?.let { saved ->
                                try { context.contentResolver.releasePersistableUriPermission(Uri.parse(saved), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) {}
                            }
                            defaultImageFolder = null
                            defaultImageFolderLabel = "Android Files save dialog"
                        }, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = themeRaised)) {
                            Text("CLEAR", color = Color.White, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Text("Used for PNG/JPG exports. CDF export keeps its separate Android Files save flow.", color = themeMuted, style = MaterialTheme.typography.bodySmall)
                    Text("CONFIRMATION", color = themeAccent, style = MaterialTheme.typography.labelMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Confirm Before Export", color = themeText, style = MaterialTheme.typography.bodyMedium)
                            Text("Ask before opening the save dialog.", color = themeMuted, style = MaterialTheme.typography.bodySmall)
                        }
                        androidx.compose.material3.Switch(checked = confirmExport, onCheckedChange = { confirmExport = it })
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Confirm Before Replace", color = themeText, style = MaterialTheme.typography.bodyMedium)
                            Text("Ask before importing a replacement.", color = themeMuted, style = MaterialTheme.typography.bodySmall)
                        }
                        androidx.compose.material3.Switch(checked = confirmReplace, onCheckedChange = { confirmReplace = it })
                    }
                    Text("RESET", color = themeAccent, style = MaterialTheme.typography.labelMedium)
                    Button(
                        onClick = {
                            selectedTheme = "Dark"
                            replacementQuality = "1080p"
                            imageFit = "Crop"
                            exportFormat = "PNG"
                            jpgQuality = 95
                            confirmExport = true
                            confirmReplace = true
                            defaultImageFolder?.let { saved -> try { context.contentResolver.releasePersistableUriPermission(Uri.parse(saved), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) {} }
                            defaultImageFolder = null
                            defaultImageFolderLabel = "Android Files save dialog"
                            status = "Settings reset to defaults."
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = themeRaised)
                    ) { Text("RESET ALL SETTINGS") }
                    Button(
                        onClick = { showSettings = false },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = themeAccent)
                    ) { Text("CLOSE SETTINGS") }
                }
            }
        }
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = themeAccent,
            onPrimary = Color.White,
            background = themeBackground,
            surface = themePanel
        )
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = themeBackground) {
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
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = themeRaised,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.clickable { showSettings = true }
                    ) {
                        Text("☰", color = themeText, style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp))
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("SAI2K", color = themeAccent, style = MaterialTheme.typography.labelLarge)
                        Text("PORTRAIT EDITOR", color = themeText, style = MaterialTheme.typography.headlineSmall)
                    }
                    Surface(color = themeRaised, shape = RoundedCornerShape(50)) {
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
                    color = themeMuted,
                    style = MaterialTheme.typography.labelSmall
                )

                Column(
                    modifier = Modifier.fillMaxWidth().background(themePanel, RoundedCornerShape(22.dp)).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("01  /  SOURCE FILE", color = themeAccent, style = MaterialTheme.typography.labelMedium)
                    Text("PORTRAIT.CDF", color = themeText, style = MaterialTheme.typography.titleLarge)
                    Text(cdfName, color = themeMuted, style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = { picker.launch(arrayOf("*/*")) },
                        enabled = !scanning,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = themeAccent)
                    ) {
                        Text(if (scanning) "SCANNING CDF…" else "OPEN & SCAN PORTRAIT.CDF", color = Color.White)
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().background(themePanel, RoundedCornerShape(22.dp)).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("02  /  PORTRAIT DATABASE", color = themeAccent, style = MaterialTheme.typography.labelMedium)
                    Text("Player code index", color = themeText, style = MaterialTheme.typography.titleLarge)
                    if (currentIndex == null) {
                        Text("Open a CDF file to scan its records and build a read-only player-code index.", color = MutedText)
                    } else {
                        Text(
                            "${currentIndex.recordsScanned} records scanned  •  ${currentIndex.metadataRecords} metadata  •  ${currentIndex.textureRecords} texture records",
                            color = themeMuted,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            "${currentIndex.portraits.size} player-code matches found",
                            color = themeText,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(
                                onClick = { showSortOptions = !showSortOptions },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = themeRaised)
                            ) {
                                Text(if (showSortOptions) "SORT BY: $sortBy  ▴" else "SORT BY: $sortBy  ▾", color = themeText, style = MaterialTheme.typography.labelMedium)
                            }
                            if (showSortOptions) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().background(themeBackground, RoundedCornerShape(12.dp)).padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    listOf("Player Code ↑", "Player Code ↓", "Record Number ↑", "Record Number ↓").forEach { option ->
                                        Button(
                                            onClick = { sortBy = option; currentPage = 0; showSortOptions = false },
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = ButtonDefaults.buttonColors(containerColor = if (sortBy == option) themeAccent else themeRaised)
                                        ) { Text(option, color = Color.White, style = MaterialTheme.typography.labelSmall) }
                                    }
                                }
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val entry = undoHistory.removeAt(undoHistory.lastIndex)
                                    replacementBitmaps.remove(entry.playerCode)?.let { if (!it.isRecycled) it.recycle() }
                                    entry.before?.let { replacementBitmaps[entry.playerCode] = it.copy(Bitmap.Config.ARGB_8888, false) }
                                    redoHistory.add(entry)
                                    status = "Undo complete for player ${entry.playerCode}."
                                },
                                enabled = undoHistory.isNotEmpty() && !exporting,
                                modifier = Modifier.weight(1f)
                            ) { Text("↶ UNDO") }
                            OutlinedButton(
                                onClick = {
                                    val entry = redoHistory.removeAt(redoHistory.lastIndex)
                                    replacementBitmaps.remove(entry.playerCode)?.let { if (!it.isRecycled) it.recycle() }
                                    replacementBitmaps[entry.playerCode] = entry.after.copy(Bitmap.Config.ARGB_8888, false)
                                    undoHistory.add(entry)
                                    status = "Redo complete for player ${entry.playerCode}."
                                },
                                enabled = redoHistory.isNotEmpty() && !exporting,
                                modifier = Modifier.weight(1f)
                            ) { Text("↷ REDO") }
                        }
                        OutlinedTextField(
                            value = search,
                            onValueChange = { search = it.filter(Char::isDigit).take(4); currentPage = 0 },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Search player code") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = MainText,
                                unfocusedTextColor = MainText,
                                focusedBorderColor = themeAccent,
                                unfocusedBorderColor = themeMuted,
                                focusedLabelColor = themeAccent,
                                unfocusedLabelColor = themeMuted,
                                cursorColor = themeAccent
                            )
                        )
                        Text("Page ${safePage + 1} of $pageCount · ${pagePortraits.size} portraits", color = themeAccent, style = MaterialTheme.typography.labelMedium)
                        if (matchingPortraits.isEmpty()) {
                            Text("No matching player codes.", color = MutedText)
                        } else {
                            if (decodingPage) {
                                Text("DECODING PAGE PREVIEWS…", color = themeAccent, style = MaterialTheme.typography.labelSmall)
                            }
                            decodedPage.chunked(4).forEach { rowItems ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    rowItems.forEach { item ->
                                        val displayBitmap = replacementBitmaps[item.record.playerCode] ?: item.bitmap
                                        Column(
                                            modifier = Modifier.weight(1f)
                                                .background(themeRaised, RoundedCornerShape(12.dp))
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
                                                        .background(themeBackground, RoundedCornerShape(8.dp)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text("ERROR", color = Color(0xFFFF8A8A), style = MaterialTheme.typography.labelSmall)
                                                }
                                            }
                                            Text(item.record.playerCode, color = themeText, style = MaterialTheme.typography.labelMedium)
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
                                Text("Browse 20 actual portrait previews per page.", color = themeMuted, style = MaterialTheme.typography.bodySmall)
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = { currentPage = (safePage - 1).coerceAtLeast(0) }, enabled = safePage > 0, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = themeRaised)) { Text("PREVIOUS") }
                                Button(onClick = { currentPage = (safePage + 1).coerceAtMost(pageCount - 1) }, enabled = safePage < pageCount - 1, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = themeAccent)) { Text("NEXT") }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier.fillMaxWidth().background(themePanel, RoundedCornerShape(22.dp)).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("03  /  EXPORT", color = themeAccent, style = MaterialTheme.typography.labelMedium)
                    Text("Export edited CDF", color = themeText, style = MaterialTheme.typography.titleLarge)
                    Text("Save location", color = themeMuted, style = MaterialTheme.typography.labelSmall)
                    Text("Choose where to save using Android Files.", color = themeText, style = MaterialTheme.typography.bodySmall)
                    Text("Output filename", color = themeMuted, style = MaterialTheme.typography.labelSmall)
                    Text("PORTRAIT.CDF_edited", color = themeText, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "${replacementBitmaps.size} replacement(s) ready to export",
                        color = themeMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        onClick = {
                            if (cdfFile == null || index == null || replacementBitmaps.isEmpty()) {
                                status = "Open a CDF and import at least one replacement first."
                            } else {
                                saveCdfLauncher.launch("PORTRAIT.CDF_edited")
                            }
                        },
                        enabled = !exporting && cdfFile != null && index != null && replacementBitmaps.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(13.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = themeAccent)
                    ) {
                        Text(if (exporting) "SAVING…" else "PORTRAIT.CDF_edited  ·  SAVE")
                    }
                    Text(
                        "Tap SAVE to open Android Files, choose any available folder, then save PORTRAIT.CDF_edited. The original CDF is never overwritten.",
                        color = themeMuted,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = themeRaised,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(15.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("CURRENT STATUS", color = themeAccent, style = MaterialTheme.typography.labelSmall)
                        Text(status, color = themeText, style = MaterialTheme.typography.bodySmall)
                    }
                }

                Text(
                    "Replacement previews are kept in memory until export. The app automatically creates and uses Download/Sai2kPortraitExport.",
                    color = themeMuted,
                    style = MaterialTheme.typography.labelSmall
                )
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

