package com.obfusc8.app

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.os.Build
import android.view.WindowManager
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

private const val MAX_DECODED_PIXELS = 25_000_000L
private const val MAX_SOURCE_BYTES = 50 * 1024 * 1024

private val Obfusc8Colors = darkColorScheme(
    primary = Color(0xFFB8A7FF), onPrimary = Color(0xFF171321),
    secondary = Color(0xFF91D9CB), background = Color(0xFF090A0F),
    surface = Color(0xFF141620), surfaceVariant = Color(0xFF202331),
    onSurface = Color(0xFFE9EAF2), onSurfaceVariant = Color(0xFFB5B8C8)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Block ordinary screenshots and non-secure display capture of workspace content.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        setContent { Obfusc8Screen() }
    }
}

@Composable
private fun Obfusc8Screen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var hideEmails by remember { mutableStateOf(true) }
    var hidePhones by remember { mutableStateOf(true) }
    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var selection by remember { mutableStateOf<Rect?>(null) }
    var dragOrigin by remember { mutableStateOf(Offset.Zero) }
    var imageViewSize by remember { mutableStateOf(IntSize.Zero) }
    var status by remember { mutableStateOf("Choose an image to begin.") }
    var isSaving by remember { mutableStateOf(false) }
    var aiRegions by remember { mutableStateOf<List<AiDetectedRegion>>(emptyList()) }
    var aiIndex by remember { mutableIntStateOf(0) }
    var isAiScanning by remember { mutableStateOf(false) }
    var vaultItemId by remember { mutableStateOf(context.getSharedPreferences("obfusc8_vault_index", 0).getString("latest_item", null)) }
    var vaultDialog by remember { mutableStateOf(false) }
    var vaultMode by remember { mutableStateOf("store") }
    var vaultCredential by remember { mutableStateOf("") }
    var vaultCredentialMode by remember { mutableStateOf("PIN") }
    var vaultBusy by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) scope.launch {
            status = "Opening image locally…"
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { readBounded(it) }
                        ?: error("Cannot read selected image")
                    try {
                        decodeBoundedImage(bytes)
                    } finally {
                        bytes.fill(0)
                    }
                }
            }
            result.onSuccess {
                sourceBitmap = it
                selection = null
                aiRegions = emptyList()
                aiIndex = 0
                status = "Image loaded. Run the offline AI scan or select a region manually."
            }.onFailure {
                sourceBitmap = null
                selection = null
                status = "Could not open image. Use a valid PNG, JPEG or WebP within the processing limit."
            }
        }
    }

    MaterialTheme(colorScheme = Obfusc8Colors) {
        Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
            Column(
                Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("OBFUSC8  /  PRIVACY WORKSPACE", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Text("Your data.\nYour control.", style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold)
                    Text("Local-first tools for removing sensitive details before you share.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("TEXT REDACTION", color = MaterialTheme.colorScheme.secondary,
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        OutlinedTextField(input, { input = it; output = "" }, label = { Text("Source text") },
                            placeholder = { Text("Paste text containing sensitive details…") },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 130.dp), minLines = 4)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(Modifier.weight(1f)) {
                                Checkbox(hideEmails, { hideEmails = it })
                                Text("Emails", Modifier.padding(top = 12.dp))
                            }
                            Row(Modifier.weight(1f)) {
                                Checkbox(hidePhones, { hidePhones = it })
                                Text("Phone numbers", Modifier.padding(top = 12.dp))
                            }
                        }
                        Button(onClick = {
                            runCatching { TextRedactor.redact(input, hideEmails, hidePhones) }
                                .onSuccess { output = it; status = "Text redaction completed locally by the Rust engine." }
                                .onFailure { output = ""; status = "Native text redaction failed. Rebuild or reinstall the app; no fallback engine was used." }
                        },
                            enabled = input.isNotBlank() && (hideEmails || hidePhones),
                            modifier = Modifier.fillMaxWidth()) {
                            Text("Generate redacted preview", fontWeight = FontWeight.Bold)
                        }
                        if (output.isNotEmpty()) {
                            Text(output, style = MaterialTheme.typography.bodyLarge)
                            OutlinedButton(onClick = { output = "" }) { Text("Clear preview") }
                        }
                    }
                }

                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("IMAGE REDACTION", color = MaterialTheme.colorScheme.secondary,
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Text("Select a region. Replace it with solid black.",
                            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        OutlinedButton(onClick = { imagePicker.launch("image/*") },
                            modifier = Modifier.fillMaxWidth()) {
                            Text(if (sourceBitmap == null) "Import image" else "Choose another image")
                        }
                        sourceBitmap?.let { bitmap ->
                            Box(
                                Modifier.fillMaxWidth().aspectRatio(bitmap.width.toFloat() / bitmap.height.toFloat())
                                    .clipToBounds().background(Color.Black)
                                    .onSizeChanged { imageViewSize = it }
                                    .pointerInput(bitmap, imageViewSize) {
                                        detectDragGestures(
                                            onDragStart = { p -> dragOrigin = p; selection = Rect(p.x, p.y, p.x, p.y) },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                val start = selection ?: return@detectDragGestures
                                                val x = change.position.x.coerceIn(0f, size.width.toFloat())
                                                val y = change.position.y.coerceIn(0f, size.height.toFloat())
                                                selection = Rect(min(dragOrigin.x, x), min(dragOrigin.y, y),
                                                    max(dragOrigin.x, x), max(dragOrigin.y, y))
                                            }
                                        )
                                    }
                            ) {
                                Image(bitmap.asImageBitmap(), "Image to redact", Modifier.fillMaxSize(),
                                    contentScale = ContentScale.FillBounds)
                                Canvas(Modifier.fillMaxSize()) {
                                    aiRegions.forEachIndexed { index, region ->
                                        val left = region.bounds.left.toFloat() * size.width / bitmap.width
                                        val top = region.bounds.top.toFloat() * size.height / bitmap.height
                                        val right = region.bounds.right.toFloat() * size.width / bitmap.width
                                        val bottom = region.bounds.bottom.toFloat() * size.height / bitmap.height
                                        drawRect(
                                            color = if (index == aiIndex) Color(0xFFFFD166) else Color(0xFF55C9B5),
                                            topLeft = Offset(left, top),
                                            size = androidx.compose.ui.geometry.Size(right - left, bottom - top),
                                            style = Stroke(2.dp.toPx())
                                        )
                                    }
                                    selection?.let { rect ->
                                        drawRect(Color.Red.copy(alpha = 0.28f), rect.topLeft, rect.size)
                                        drawRect(Color.Red, rect.topLeft, rect.size, style = Stroke(3.dp.toPx()))
                                    }
                                }
                            }
                            Text(bitmap.width.toString() + " × " + bitmap.height + " px • Drag to mark the area",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = {
                                        isAiScanning = true
                                        status = "Scanning locally for text and faces…"
                                        scope.launch {
                                            val result = withContext(Dispatchers.Default) {
                                                runCatching { OnDeviceAiScanner.scan(bitmap) }
                                            }
                                            isAiScanning = false
                                            result.onSuccess { regions ->
                                                aiRegions = regions
                                                aiIndex = 0
                                                val first = regions.firstOrNull()
                                                if (first != null && imageViewSize.width > 0 && imageViewSize.height > 0) {
                                                    selection = Rect(
                                                        first.bounds.left.toFloat() * imageViewSize.width / bitmap.width,
                                                        first.bounds.top.toFloat() * imageViewSize.height / bitmap.height,
                                                        first.bounds.right.toFloat() * imageViewSize.width / bitmap.width,
                                                        first.bounds.bottom.toFloat() * imageViewSize.height / bitmap.height
                                                    )
                                                    status = "Found ${regions.size} candidate regions. Review each highlighted box before redacting."
                                                } else {
                                                    selection = null
                                                    status = "No candidates detected. This does not prove the image contains no sensitive data."
                                                }
                                            }.onFailure {
                                                status = "On-device AI scan failed: " + (it.message ?: "model unavailable")
                                            }
                                        }
                                    },
                                    enabled = !isAiScanning,
                                    modifier = Modifier.weight(1f)
                                ) { Text(if (isAiScanning) "Scanning…" else "Scan with AI") }
                                OutlinedButton(
                                    onClick = {
                                        if (aiRegions.isNotEmpty()) {
                                            aiIndex = (aiIndex + 1) % aiRegions.size
                                            val region = aiRegions[aiIndex]
                                            selection = Rect(
                                                region.bounds.left.toFloat() * imageViewSize.width / bitmap.width,
                                                region.bounds.top.toFloat() * imageViewSize.height / bitmap.height,
                                                region.bounds.right.toFloat() * imageViewSize.width / bitmap.width,
                                                region.bounds.bottom.toFloat() * imageViewSize.height / bitmap.height
                                            )
                                            status = "Selected suggestion " + (aiIndex + 1) + "/" + aiRegions.size + ": " + region.category + ". Review before exporting."
                                        }
                                    },
                                    enabled = aiRegions.isNotEmpty() && !isAiScanning,
                                    modifier = Modifier.weight(1f)
                                ) { Text(if (aiRegions.isEmpty()) "No suggestions" else "Next suggestion") }
                            }
                            if (aiRegions.isNotEmpty()) {
                                Text(
                                    "AI candidate " + (aiIndex + 1) + "/" + aiRegions.size + ": " + aiRegions[aiIndex].category + ". Suggestions can miss content or flag harmless content; inspect the full image.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(onClick = { selection = null }, Modifier.weight(1f)) {
                                    Text("Clear selection")
                                }
                                Button(
                                    onClick = {
                                        val selected = selection
                                        if ((selected == null && aiRegions.isEmpty()) || imageViewSize.width <= 0 || imageViewSize.height <= 0) {
                                            status = "Select a region before exporting."
                                        } else {
                                            isSaving = true
                                            status = "Redacting, exporting and verifying…"
                                            scope.launch {
                                                val result = withContext(Dispatchers.IO) {
                                                    runCatching {
                                                        exportVerifiedPng(context, bitmap, selected, aiRegions,
                                                            imageViewSize.width, imageViewSize.height)
                                                    }
                                                }
                                                isSaving = false
                                                status = if (result.isSuccess)
                                                    "Verified PNG saved to Pictures/Obfusc8. All selected candidate regions were checked."
                                                else "Export or verification failed. Output was not accepted."
                                            }
                                        }
                                    },
                                    enabled = !isSaving && (selection != null || aiRegions.isNotEmpty()),
                                    modifier = Modifier.weight(1f)
                                ) { Text(if (isSaving) "Working…" else "Redact & export") }
                            }
                        }
                        Text(status, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("ENCRYPTED RECOVERY VAULT", color = MaterialTheme.colorScheme.secondary,
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Text("Keep an encrypted copy of the untouched original. Restoring returns it to this workspace; it never reverses a permanently redacted export.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(onClick = { vaultMode = "store"; vaultCredential = ""; vaultCredentialMode = "PIN"; vaultDialog = true },
                            enabled = sourceBitmap != null && !vaultBusy, modifier = Modifier.fillMaxWidth()) {
                            Text("Save original to encrypted vault")
                        }
                        OutlinedButton(onClick = { vaultMode = "restore"; vaultCredential = ""; vaultCredentialMode = context.getSharedPreferences("obfusc8_vault_index", 0).getString("credential_mode", "PIN") ?: "PIN"; vaultDialog = true },
                            enabled = vaultItemId != null && !vaultBusy, modifier = Modifier.fillMaxWidth()) {
                            Text("Unlock & restore original")
                        }
                        if (vaultItemId != null) Text("An encrypted recovery copy is stored on this device.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                if (vaultDialog) {
                    AlertDialog(
                        onDismissRequest = { if (!vaultBusy) { vaultDialog = false; vaultCredential = "" } },
                        title = { Text(if (vaultMode == "store") "Protect original" else "Unlock recovery copy") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Choose a 6–12 digit PIN or a strong passphrase of 16–128 characters. The credential cannot be reset; keep it somewhere safe.")
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(selected = vaultCredentialMode == "PIN", onClick = { vaultCredentialMode = "PIN"; vaultCredential = "" }, label = { Text("PIN") })
                                    FilterChip(selected = vaultCredentialMode == "PASSPHRASE", onClick = { vaultCredentialMode = "PASSPHRASE"; vaultCredential = "" }, label = { Text("Passphrase") })
                                }
                                OutlinedTextField(
                                    value = vaultCredential,
                                    onValueChange = { value ->
                                        val valid = if (vaultCredentialMode == "PIN") value.length <= 12 && value.all(Char::isDigit) else value.length <= 128 && value.none(Char::isISOControl)
                                        if (valid) vaultCredential = value
                                    },
                                    label = { Text(if (vaultCredentialMode == "PIN") "Vault PIN" else "Vault passphrase") },
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = if (vaultCredentialMode == "PIN") KeyboardType.NumberPassword else KeyboardType.Password),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        },
                        confirmButton = {
                            TextButton(
                                enabled = !vaultBusy && if (vaultCredentialMode == "PIN") vaultCredential.length in 6..12 else vaultCredential.length in 16..128,
                                onClick = {
                                val credential = vaultCredential.toCharArray()
                                val selectedCredentialMode = if (vaultCredentialMode == "PIN") VaultCredentialMode.PIN else VaultCredentialMode.PASSPHRASE
                                vaultCredential = ""
                                vaultBusy = true
                                vaultDialog = false
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        runCatching {
                                            try {
                                            if (vaultMode == "store") {
                                                val bitmap = sourceBitmap ?: error("Choose an image first")
                                                val stream = ByteArrayOutputStream()
                                                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
                                                val original = stream.toByteArray()
                                                val id = java.util.UUID.randomUUID().toString()
                                                try { RecoveryVault.store(context, id, original, credential, selectedCredentialMode) }
                                                finally { original.fill(0); stream.reset() }
                                                context.getSharedPreferences("obfusc8_vault_index", 0).edit()
                                                    .putString("latest_item", id).putString("credential_mode", vaultCredentialMode).apply()
                                                id
                                            } else {
                                                val id = vaultItemId ?: error("No recovery copy found")
                                                val restored = RecoveryVault.restore(context, id, credential, selectedCredentialMode)
                                                try {
                                                    val bitmap = BitmapFactory.decodeByteArray(restored, 0, restored.size)
                                                        ?: error("Recovery data is not a supported image")
                                                    require(bitmap.width.toLong() * bitmap.height <= MAX_DECODED_PIXELS)
                                                    bitmap
                                                } finally { restored.fill(0) }
                                            }
                                            } finally {
                                                credential.fill('\u0000')
                                            }
                                        }
                                    }
                                    vaultBusy = false
                                    result.onSuccess { value ->
                                        if (vaultMode == "store") {
                                            vaultItemId = value as String
                                            status = "Original encrypted in the local recovery vault."
                                        } else {
                                            sourceBitmap = value as Bitmap
                                            selection = null
                                            status = "Original restored into the workspace. No redacted export was altered."
                                        }
                                    }.onFailure { status = it.message ?: "Vault operation failed." }
                                }
                            }) { Text(if (vaultMode == "store") "Encrypt & save" else "Unlock") }
                        },
                        dismissButton = { TextButton(onClick = { vaultDialog = false; vaultCredential = "" }, enabled = !vaultBusy) { Text("Cancel") } }
                    )
                }

                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("EXPORT SAFETY", color = MaterialTheme.colorScheme.secondary,
                            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Text("A new flattened PNG is created, reopened, and every pixel in the selected rectangle is checked for opaque black. Decoding and re-encoding drops source-file metadata. The original is not modified or deleted.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text("Created by f4lkN Studios  •  Privacy by design",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Verification covers the selected rectangle only. Review the image and ensure every sensitive detail was selected before sharing.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private class WipingByteArrayOutputStream : ByteArrayOutputStream() {
    fun wipe() {
        buf.fill(0)
        reset()
    }
}

private fun readBounded(input: java.io.InputStream): ByteArray {
    val output = WipingByteArrayOutputStream()
    val buffer = ByteArray(16 * 1024)
    return try {
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= MAX_SOURCE_BYTES) { "Source file exceeds the 50 MiB import limit" }
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    } finally {
        buffer.fill(0)
        output.wipe()
    }
}

private fun decodeBoundedImage(bytes: ByteArray): Bitmap {
    require(bytes.isNotEmpty()) { "Empty image" }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Unsupported image" }
    require(bounds.outWidth.toLong() * bounds.outHeight.toLong() <= 200_000_000L) {
        "Source image exceeds hard pixel limit"
    }
    var sample = 1
    while (ceil(bounds.outWidth.toDouble() / sample) *
        ceil(bounds.outHeight.toDouble() / sample) > MAX_DECODED_PIXELS) sample *= 2
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
        BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: error("Image decoder returned no bitmap")
    require(decoded.width.toLong() * decoded.height.toLong() <= MAX_DECODED_PIXELS)
    return decoded.copy(Bitmap.Config.ARGB_8888, false) ?: error("Could not create processing bitmap")
}

private fun redactBitmapWithRust(
    source: Bitmap,
    regions: List<android.graphics.Rect>
): Bitmap {
    val pixelCount = source.width.toLong() * source.height.toLong()
    require(pixelCount in 1..25_000_000L) { "Image exceeds the native processing limit" }
    require(regions.isNotEmpty() && regions.size <= 100) { "Select between 1 and 100 regions" }
    regions.forEach { region ->
        require(region.left >= 0 && region.top >= 0 &&
            region.right <= source.width && region.bottom <= source.height &&
            region.width() >= 2 && region.height() >= 2) { "AI region is outside image bounds" }
    }

    val argb = IntArray(pixelCount.toInt())
    val rgba = ByteArray(pixelCount.toInt() * 4)
    var working = rgba
    try {
        source.getPixels(argb, 0, source.width, 0, 0, source.width, source.height)
        for (i in argb.indices) {
            val color = argb[i]
            val offset = i * 4
            rgba[offset] = (color ushr 16).toByte()
            rgba[offset + 1] = (color ushr 8).toByte()
            rgba[offset + 2] = color.toByte()
            rgba[offset + 3] = (color ushr 24).toByte()
        }
        for (region in regions) {
            val next = NativeRedactor.fillBlackRgba8Native(
                working, source.width, source.height,
                region.left, region.top, region.width(), region.height()
            )
            check(next.size == rgba.size) { "Native image output length mismatch" }
            working.fill(0)
            working = next
        }
        for (i in argb.indices) {
            val offset = i * 4
            val r = working[offset].toInt() and 0xFF
            val g = working[offset + 1].toInt() and 0xFF
            val b = working[offset + 2].toInt() and 0xFF
            val a = working[offset + 3].toInt() and 0xFF
            argb[i] = android.graphics.Color.argb(a, r, g, b)
        }
        return Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888).apply {
            setPixels(argb, 0, source.width, 0, 0, source.width, source.height)
        }
    } finally {
        argb.fill(0)
        working.fill(0)
        if (working !== rgba) rgba.fill(0)
    }
}

private fun exportVerifiedPng(
    context: android.content.Context,
    source: Bitmap,
    selection: Rect?,
    suggestions: List<AiDetectedRegion>,
    viewWidth: Int,
    viewHeight: Int
): Uri {
    require(viewWidth > 0 && viewHeight > 0)
    require(suggestions.size <= 100) { "Too many AI suggestions; review and rescan a smaller image" }
    val regions = suggestions.map { android.graphics.Rect(it.bounds) }.toMutableList()
    selection?.let { manual ->
        val left = (manual.left * source.width / viewWidth).toInt().coerceIn(0, source.width - 1)
        val top = (manual.top * source.height / viewHeight).toInt().coerceIn(0, source.height - 1)
        val right = ceil(manual.right * source.width / viewWidth).toInt().coerceIn(left + 1, source.width)
        val bottom = ceil(manual.bottom * source.height / viewHeight).toInt().coerceIn(top + 1, source.height)
        val manualRegion = android.graphics.Rect(left, top, right, bottom)
        if (regions.none { it == manualRegion }) regions += manualRegion
    }
    require(regions.isNotEmpty()) { "Select a region or run the AI scan before exporting" }
    require(regions.all { it.width() >= 2 && it.height() >= 2 }) { "Selection is too small" }

    val flattened = redactBitmapWithRust(source, regions)
    val bytes = ByteArrayOutputStream().use { stream ->
        check(flattened.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "PNG encoding failed" }
        stream.toByteArray()
    }
    check(bytes.isNotEmpty())

    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "obfusc8-redacted-" + java.util.UUID.randomUUID() + ".png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Obfusc8")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val resolver = context.contentResolver
    val outputUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: error("Could not create output file")
    return try {
        resolver.openOutputStream(outputUri, "w")?.use { it.write(bytes) }
            ?: error("Could not write output file")
        val reopened = resolver.openInputStream(outputUri)?.use { BitmapFactory.decodeStream(it) }
            ?: error("Could not reopen exported PNG")
        try {
            check(reopened.width == flattened.width && reopened.height == flattened.height) {
                "Export dimensions changed"
            }
            for (region in regions) {
                for (y in region.top until region.bottom) for (x in region.left until region.right) {
                    check(reopened.getPixel(x, y) == android.graphics.Color.BLACK) {
                        "Saved redaction verification failed"
                    }
                }
            }
        } finally {
            reopened.recycle()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val publish = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            check(resolver.update(outputUri, publish, null, null) == 1) {
                "Could not publish verified export"
            }
        }
        outputUri
    } catch (failure: Throwable) {
        resolver.delete(outputUri, null, null)
        throw failure
    } finally {
        flattened.recycle()
        bytes.fill(0)
    }
}
