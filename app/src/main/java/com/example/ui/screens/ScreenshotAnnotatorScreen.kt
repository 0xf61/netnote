package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HideImage
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.LocalVisionAiEngine
import com.example.ui.theme.NetNotOrange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class MarkupTool(val labelTr: String) {
    CROP("Area"),
    PEN("Pen"),
    HIGHLIGHT("Highlight"),
    RECT("Box"),
    REDACT("Redact")
}

private data class MarkupStroke(
    val tool: MarkupTool,
    val color: Color,
    val strokeWidthNorm: Float,
    val points: List<Offset>
)

object AttachmentImageHelper {
    fun attachmentsDir(context: Context): File =
        File(context.filesDir, "attachments").apply { mkdirs() }

    fun loadAttachmentBitmap(context: Context, fileName: String?): Bitmap? {
        if (fileName.isNullOrBlank()) return null
        val f = File(attachmentsDir(context), fileName)
        if (!f.exists()) return null
        return runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
    }

    fun decodeUriBitmap(context: Context, uri: Uri, maxDim: Int = 1800): Bitmap? {
        return runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            var sample = 1
            while (opts.outWidth / sample > maxDim || opts.outHeight / sample > maxDim) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        }.getOrNull()
    }

    fun saveAnnotatedBitmap(context: Context, bitmap: Bitmap): String {
        val fileName = "shot_${UUID.randomUUID().toString().take(8)}.jpg"
        val outFile = File(attachmentsDir(context), fileName)
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, fos)
        }
        return fileName
    }

    fun saveBitmap(context: Context, bitmap: Bitmap): String? {
        return runCatching { saveAnnotatedBitmap(context, bitmap) }.getOrNull()
    }
}

/**
 * Minimal full-bleed Screenshot Capture, Region Crop & Opt-In OCR Studio.
 * - Drag directly on the screenshot to crop/select a specific area.
 * - OCR runs ONLY when requested and ONLY on the selected region; attaching OCR text is strictly opt-in.
 */
@Composable
fun ScreenshotAnnotatorScreen(
    initialBitmap: Bitmap?,
    initialUri: Uri?,
    initialCaption: String = "",
    onRequestSystemCapture: (() -> Unit)? = null,
    onSaveAnnotatedImage: (savedFileName: String, caption: String, ocrText: String, objectTags: List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var sourceBitmap by remember { mutableStateOf(initialBitmap) }
    var caption by remember { mutableStateOf(initialCaption) }
    var selectedTool by remember { mutableStateOf(MarkupTool.CROP) }
    var selectedColor by remember { mutableStateOf(NetNotOrange) }
    val strokes = remember { mutableStateListOf<MarkupStroke>() }
    var activePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    // Normalized 0f..1f region selection box for cropping & targeted region OCR
    var cropRectNorm by remember { mutableStateOf<RectF?>(null) }
    var dragOriginNorm by remember { mutableStateOf<Offset?>(null) }

    // Opt-in OCR state (OFF by default — never dumps full screen into the note!)
    var isRunningOcr by remember { mutableStateOf(false) }
    var extractedOcrText by remember { mutableStateOf("") }
    var extractedObjectTags by remember { mutableStateOf<List<String>>(emptyList()) }
    var showOcrSheet by remember { mutableStateOf(false) }
    var attachOcrToNote by remember { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf(false) }

    val palette = listOf(
        NetNotOrange,
        Color(0xFFFFFFFF),
        Color(0xFFFFD43B),
        Color(0xFF4ADE80),
        Color(0xFF60A5FA)
    )

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            AttachmentImageHelper.decodeUriBitmap(context, uri)?.let { decoded ->
                sourceBitmap = decoded
                strokes.clear()
                cropRectNorm = null
                extractedOcrText = ""
                showOcrSheet = false
                attachOcrToNote = false
            }
        }
    }

    LaunchedEffect(initialBitmap) {
        if (initialBitmap != null) {
            sourceBitmap = initialBitmap
            cropRectNorm = null
            extractedOcrText = ""
            showOcrSheet = false
            attachOcrToNote = false
        }
    }

    LaunchedEffect(initialUri) {
        if (sourceBitmap == null && initialUri != null) {
            sourceBitmap = AttachmentImageHelper.decodeUriBitmap(context, initialUri)
        }
    }

    BackHandler { onDismiss() }

    fun computeImageRect(viewW: Float, viewH: Float, bmp: Bitmap): RectF {
        if (viewW <= 0f || viewH <= 0f || bmp.width <= 0 || bmp.height <= 0) return RectF(0f, 0f, 1f, 1f)
        val scale = min(viewW / bmp.width.toFloat(), viewH / bmp.height.toFloat())
        val drawW = bmp.width * scale
        val drawH = bmp.height * scale
        val left = (viewW - drawW) / 2f
        val top = (viewH - drawH) / 2f
        return RectF(left, top, left + drawW, top + drawH)
    }

    fun cropBitmapRegion(bmp: Bitmap, normRect: RectF?): Bitmap {
        if (normRect == null || normRect.width() < 0.03f || normRect.height() < 0.03f) return bmp
        val left = (normRect.left * bmp.width).roundToInt().coerceIn(0, bmp.width - 1)
        val top = (normRect.top * bmp.height).roundToInt().coerceIn(0, bmp.height - 1)
        val right = (normRect.right * bmp.width).roundToInt().coerceIn(left + 1, bmp.width)
        val bottom = (normRect.bottom * bmp.height).roundToInt().coerceIn(top + 1, bmp.height)
        val w = (right - left).coerceAtLeast(1)
        val h = (bottom - top).coerceAtLeast(1)
        return runCatching { Bitmap.createBitmap(bmp, left, top, w, h) }.getOrDefault(bmp)
    }

    fun renderAnnotatedBitmap(base: Bitmap): Bitmap {
        val out = base.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = android.graphics.Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()
        val minDim = min(w, h)

        strokes.forEach { st ->
            if (st.points.isEmpty()) return@forEach
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = st.color.toArgb()
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = max(4f, st.strokeWidthNorm * minDim)
            }
            when (st.tool) {
                MarkupTool.PEN -> {
                    paint.style = Paint.Style.STROKE
                    val path = android.graphics.Path()
                    path.moveTo(st.points.first().x * w, st.points.first().y * h)
                    st.points.drop(1).forEach { pt -> path.lineTo(pt.x * w, pt.y * h) }
                    canvas.drawPath(path, paint)
                }
                MarkupTool.HIGHLIGHT -> {
                    paint.style = Paint.Style.STROKE
                    paint.alpha = 110
                    paint.strokeWidth = max(14f, st.strokeWidthNorm * minDim * 2.8f)
                    val path = android.graphics.Path()
                    path.moveTo(st.points.first().x * w, st.points.first().y * h)
                    st.points.drop(1).forEach { pt -> path.lineTo(pt.x * w, pt.y * h) }
                    canvas.drawPath(path, paint)
                }
                MarkupTool.RECT -> {
                    paint.style = Paint.Style.STROKE
                    val a = st.points.first()
                    val b = st.points.last()
                    canvas.drawRect(
                        min(a.x, b.x) * w,
                        min(a.y, b.y) * h,
                        max(a.x, b.x) * w,
                        max(a.y, b.y) * h,
                        paint
                    )
                }
                MarkupTool.REDACT -> {
                    paint.style = Paint.Style.FILL
                    paint.color = android.graphics.Color.BLACK
                    val a = st.points.first()
                    val b = st.points.last()
                    canvas.drawRect(
                        min(a.x, b.x) * w,
                        min(a.y, b.y) * h,
                        max(a.x, b.x) * w,
                        max(a.y, b.y) * h,
                        paint
                    )
                }
                MarkupTool.CROP -> Unit
            }
        }
        return cropBitmapRegion(out, cropRectNorm)
    }

    fun runTargetedOcr() {
        val bmp = sourceBitmap ?: return
        if (isRunningOcr) return
        isRunningOcr = true
        copiedNotice = false
        scope.launch {
            val targetRegion = withContext(Dispatchers.Default) { cropBitmapRegion(bmp, cropRectNorm) }
            val result = withContext(Dispatchers.Default) { LocalVisionAiEngine.analyzeBitmap(targetRegion) }
            extractedOcrText = result.extractedText.trim()
            extractedObjectTags = result.suggestedTags
            isRunningOcr = false
            showOcrSheet = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Minimal Floating Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onDismiss,
                modifier = Modifier.testTag("annotator_back_button"),
                shape = CircleShape,
                color = Color(0xFF1C1C1E)
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (strokes.isNotEmpty() || cropRectNorm != null) {
                    Surface(
                        onClick = {
                            if (strokes.isNotEmpty()) {
                                strokes.removeAt(strokes.lastIndex)
                            } else {
                                cropRectNorm = null
                            }
                        },
                        shape = CircleShape,
                        color = Color(0xFF1C1C1E)
                    ) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(40.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Undo,
                                contentDescription = "Undo",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }

                if (sourceBitmap != null) {
                    // On-Demand Targeted OCR pill (runs ONLY on selected region when tapped!)
                    Surface(
                        onClick = { runTargetedOcr() },
                        modifier = Modifier.testTag("annotator_ocr_button"),
                        shape = CircleShape,
                        color = if (showOcrSheet || attachOcrToNote) Color(0xFF2C2C2E) else Color(0xFF1C1C1E)
                    ) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (isRunningOcr) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = NetNotOrange
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.DocumentScanner,
                                    contentDescription = "Read text from selected area",
                                    tint = if (attachOcrToNote) NetNotOrange else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = "OCR",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (attachOcrToNote) NetNotOrange else Color.White
                            )
                        }
                    }

                    // Apply Crop in-place if region is selected
                    if (cropRectNorm != null && selectedTool == MarkupTool.CROP) {
                        Surface(
                            onClick = {
                                val bmp = sourceBitmap
                                val rect = cropRectNorm
                                if (bmp != null && rect != null) {
                                    sourceBitmap = cropBitmapRegion(bmp, rect)
                                    cropRectNorm = null
                                    strokes.clear()
                                }
                            },
                            shape = CircleShape,
                            color = Color(0xFF1C1C1E)
                        ) {
                            Text(
                                text = "Crop",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            )
                        }
                    }

                    // Primary Save pill
                    Surface(
                        onClick = {
                            val bmp = sourceBitmap ?: return@Surface
                            val finalBmp = renderAnnotatedBitmap(bmp)
                            val savedFile = AttachmentImageHelper.saveAnnotatedBitmap(context, finalBmp)
                            val ocrToAttach = if (attachOcrToNote) extractedOcrText else ""
                            onSaveAnnotatedImage(
                                savedFile,
                                caption.trim(),
                                ocrToAttach,
                                extractedObjectTags
                            )
                        },
                        modifier = Modifier.testTag("annotator_save_button"),
                        shape = CircleShape,
                        color = NetNotOrange
                    ) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Check,
                                contentDescription = "Save",
                                tint = Color.Black,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Save",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.Black
                            )
                        }
                    }
                }
            }
        }

        // Main Interactive Preview Canvas
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = sourceBitmap
            if (bmp == null) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    if (onRequestSystemCapture != null) {
                        Surface(
                            onClick = onRequestSystemCapture,
                            modifier = Modifier
                                .fillMaxWidth(0.75f)
                                .testTag("annotator_system_capture_button"),
                            shape = CircleShape,
                            color = NetNotOrange
                        ) {
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Screenshot,
                                    contentDescription = null,
                                    tint = Color.Black,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text(
                                    text = "Capture screen",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.Black
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth(0.75f)
                            .testTag("annotator_pick_photo_button"),
                        shape = CircleShape,
                        color = Color(0xFF1C1C1E)
                    ) {
                        Row(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PhotoLibrary,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = "Choose from gallery",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                        }
                    }
                }
            } else {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Capture",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )

                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(bmp, selectedTool, selectedColor) {
                            detectDragGestures(
                                onDragStart = { pos ->
                                    val rect = computeImageRect(canvasSize.width.toFloat(), canvasSize.height.toFloat(), bmp)
                                    val nx = ((pos.x - rect.left) / rect.width()).coerceIn(0f, 1f)
                                    val ny = ((pos.y - rect.top) / rect.height()).coerceIn(0f, 1f)
                                    if (selectedTool == MarkupTool.CROP) {
                                        dragOriginNorm = Offset(nx, ny)
                                        cropRectNorm = RectF(nx, ny, nx, ny)
                                    } else {
                                        activePoints = listOf(Offset(nx, ny))
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val rect = computeImageRect(canvasSize.width.toFloat(), canvasSize.height.toFloat(), bmp)
                                    val nx = ((change.position.x - rect.left) / rect.width()).coerceIn(0f, 1f)
                                    val ny = ((change.position.y - rect.top) / rect.height()).coerceIn(0f, 1f)
                                    if (selectedTool == MarkupTool.CROP) {
                                        val origin = dragOriginNorm ?: Offset(nx, ny)
                                        cropRectNorm = RectF(
                                            min(origin.x, nx),
                                            min(origin.y, ny),
                                            max(origin.x, nx),
                                            max(origin.y, ny)
                                        )
                                    } else {
                                        activePoints = if (selectedTool == MarkupTool.PEN || selectedTool == MarkupTool.HIGHLIGHT) {
                                            activePoints + Offset(nx, ny)
                                        } else {
                                            listOf(activePoints.firstOrNull() ?: Offset(nx, ny), Offset(nx, ny))
                                        }
                                    }
                                },
                                onDragEnd = {
                                    if (selectedTool == MarkupTool.CROP) {
                                        val r = cropRectNorm
                                        if (r != null && (r.width() < 0.04f || r.height() < 0.04f)) {
                                            cropRectNorm = null
                                        }
                                        dragOriginNorm = null
                                    } else {
                                        if (activePoints.isNotEmpty()) {
                                            strokes.add(
                                                MarkupStroke(
                                                    tool = selectedTool,
                                                    color = if (selectedTool == MarkupTool.REDACT) Color.Black else selectedColor,
                                                    strokeWidthNorm = 0.009f,
                                                    points = activePoints
                                                )
                                            )
                                        }
                                        activePoints = emptyList()
                                    }
                                },
                                onDragCancel = {
                                    activePoints = emptyList()
                                    dragOriginNorm = null
                                }
                            )
                        }
                ) {
                    val rect = computeImageRect(size.width, size.height, bmp)
                    val minDim = min(rect.width(), rect.height())

                    fun drawStrokeItem(st: MarkupStroke) {
                        if (st.points.isEmpty()) return
                        fun mapPt(p: Offset) = Offset(rect.left + p.x * rect.width(), rect.top + p.y * rect.height())
                        val strokePx = max(3f, st.strokeWidthNorm * minDim)
                        when (st.tool) {
                            MarkupTool.PEN, MarkupTool.HIGHLIGHT -> {
                                val path = Path()
                                val first = mapPt(st.points.first())
                                path.moveTo(first.x, first.y)
                                st.points.drop(1).forEach { pt ->
                                    val mp = mapPt(pt)
                                    path.lineTo(mp.x, mp.y)
                                }
                                drawPath(
                                    path = path,
                                    color = if (st.tool == MarkupTool.HIGHLIGHT) st.color.copy(alpha = 0.4f) else st.color,
                                    style = Stroke(
                                        width = if (st.tool == MarkupTool.HIGHLIGHT) strokePx * 2.8f else strokePx,
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }
                            MarkupTool.RECT -> {
                                val a = mapPt(st.points.first())
                                val b = mapPt(st.points.last())
                                drawRect(
                                    color = st.color,
                                    topLeft = Offset(min(a.x, b.x), min(a.y, b.y)),
                                    size = Size(abs(b.x - a.x), abs(b.y - a.y)),
                                    style = Stroke(width = strokePx)
                                )
                            }
                            MarkupTool.REDACT -> {
                                val a = mapPt(st.points.first())
                                val b = mapPt(st.points.last())
                                drawRect(
                                    color = Color.Black,
                                    topLeft = Offset(min(a.x, b.x), min(a.y, b.y)),
                                    size = Size(abs(b.x - a.x), abs(b.y - a.y))
                                )
                            }
                            MarkupTool.CROP -> Unit
                        }
                    }

                    strokes.forEach(::drawStrokeItem)
                    if (activePoints.isNotEmpty()) {
                        drawStrokeItem(
                            MarkupStroke(
                                tool = selectedTool,
                                color = if (selectedTool == MarkupTool.REDACT) Color.Black else selectedColor,
                                strokeWidthNorm = 0.009f,
                                points = activePoints
                            )
                        )
                    }

                    // Draw clean dimmed scrim + crisp selection frame for Crop / Region OCR
                    cropRectNorm?.let { cr ->
                        val cLeft = rect.left + cr.left * rect.width()
                        val cTop = rect.top + cr.top * rect.height()
                        val cRight = rect.left + cr.right * rect.width()
                        val cBottom = rect.top + cr.bottom * rect.height()
                        val scrim = Color.Black.copy(alpha = 0.56f)

                        // Top / bottom / left / right scrim around selected region
                        drawRect(scrim, Offset(rect.left, rect.top), Size(rect.width(), (cTop - rect.top).coerceAtLeast(0f)))
                        drawRect(scrim, Offset(rect.left, cBottom), Size(rect.width(), (rect.bottom - cBottom).coerceAtLeast(0f)))
                        drawRect(scrim, Offset(rect.left, cTop), Size((cLeft - rect.left).coerceAtLeast(0f), (cBottom - cTop).coerceAtLeast(0f)))
                        drawRect(scrim, Offset(cRight, cTop), Size((rect.right - cRight).coerceAtLeast(0f), (cBottom - cTop).coerceAtLeast(0f)))

                        // Selection outline + corner handles
                        drawRect(
                            color = Color.White,
                            topLeft = Offset(cLeft, cTop),
                            size = Size((cRight - cLeft).coerceAtLeast(1f), (cBottom - cTop).coerceAtLeast(1f)),
                            style = Stroke(width = 2.dp.toPx())
                        )
                        val handleLen = 14.dp.toPx()
                        val hw = 3.dp.toPx()
                        // Top-left
                        drawLine(NetNotOrange, Offset(cLeft, cTop), Offset(cLeft + handleLen, cTop), hw, StrokeCap.Round)
                        drawLine(NetNotOrange, Offset(cLeft, cTop), Offset(cLeft, cTop + handleLen), hw, StrokeCap.Round)
                        // Top-right
                        drawLine(NetNotOrange, Offset(cRight, cTop), Offset(cRight - handleLen, cTop), hw, StrokeCap.Round)
                        drawLine(NetNotOrange, Offset(cRight, cTop), Offset(cRight, cTop + handleLen), hw, StrokeCap.Round)
                        // Bottom-left
                        drawLine(NetNotOrange, Offset(cLeft, cBottom), Offset(cLeft + handleLen, cBottom), hw, StrokeCap.Round)
                        drawLine(NetNotOrange, Offset(cLeft, cBottom), Offset(cLeft, cBottom - handleLen), hw, StrokeCap.Round)
                        // Bottom-right
                        drawLine(NetNotOrange, Offset(cRight, cBottom), Offset(cRight - handleLen, cBottom), hw, StrokeCap.Round)
                        drawLine(NetNotOrange, Offset(cRight, cBottom), Offset(cRight, cBottom - handleLen), hw, StrokeCap.Round)
                    }
                }
            }
        }

        // Opt-In OCR Result Card (shown ONLY when the user explicitly tapped OCR!)
        AnimatedVisibility(visible = showOcrSheet) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                shape = RoundedCornerShape(18.dp),
                color = Color(0xFF161618)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (cropRectNorm != null) "Selected area text" else "Extracted text",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (extractedOcrText.isNotBlank()) {
                                Surface(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(extractedOcrText))
                                        copiedNotice = true
                                    },
                                    shape = CircleShape,
                                    color = Color(0xFF262629)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.ContentCopy,
                                            contentDescription = "Copy",
                                            tint = Color.White,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = if (copiedNotice) "Copied" else "Copy",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable { showOcrSheet = false },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Close",
                                    tint = Color(0xFF9A9A9E),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    if (extractedOcrText.isBlank()) {
                        Text(
                            text = "No text found",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF9A9A9E)
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 110.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = extractedOcrText,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFE5E5EA)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Attach to note",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White
                            )
                            Switch(
                                checked = attachOcrToNote,
                                onCheckedChange = { attachOcrToNote = it },
                                modifier = Modifier.testTag("annotator_attach_ocr_switch")
                            )
                        }
                    }
                }
            }
        }

        // Minimal Bottom Controls (only when image is present)
        if (sourceBitmap != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Single minimal caption input pill
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF161618)
                ) {
                    BasicTextField(
                        value = caption,
                        onValueChange = { caption = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
                        cursorBrush = SolidColor(NetNotOrange),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        decorationBox = { inner ->
                            if (caption.isEmpty()) {
                                Text(
                                    text = "Add a note...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFF777A82)
                                )
                            }
                            inner()
                        }
                    )
                }

                // Color dots appear ONLY when a drawing tool (not Crop/Redact) is active
                AnimatedVisibility(visible = selectedTool != MarkupTool.CROP && selectedTool != MarkupTool.REDACT) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            palette.forEach { c ->
                                val active = selectedColor == c
                                Box(
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(c)
                                        .border(
                                            width = if (active) 2.5.dp else 0.dp,
                                            color = if (active) Color.White else Color.Transparent,
                                            shape = CircleShape
                                        )
                                        .clickable { selectedColor = c }
                                )
                            }
                        }
                    }
                }

                // Clean single-row tool bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val toolIcons = mapOf(
                        MarkupTool.CROP to Icons.Filled.Crop,
                        MarkupTool.PEN to Icons.Filled.Edit,
                        MarkupTool.HIGHLIGHT to Icons.Filled.Brush,
                        MarkupTool.RECT to Icons.Filled.CropSquare,
                        MarkupTool.REDACT to Icons.Filled.HideImage
                    )
                    MarkupTool.entries.forEach { tool ->
                        val active = selectedTool == tool
                        Surface(
                            onClick = { selectedTool = tool },
                            shape = CircleShape,
                            color = if (active) Color.White else Color(0xFF161618)
                        ) {
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = toolIcons[tool] ?: Icons.Filled.Edit,
                                    contentDescription = tool.labelTr,
                                    tint = if (active) Color.Black else Color(0xFFD1D1D6),
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = tool.labelTr,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (active) Color.Black else Color(0xFFD1D1D6)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
