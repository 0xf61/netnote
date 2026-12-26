package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.ExtractedActionItem
import com.example.ai.LocalAiAnalysis
import com.example.audio.AudioPlaybackState
import com.example.model.SpaceSummary
import com.example.model.VaultItem
import com.example.model.VaultItemType
import com.example.ui.components.MarkdownPreview
import com.example.ui.components.vectorIcon
import com.example.ui.theme.FiraCodeFontFamily
import com.example.ui.theme.PhosphorGreen
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val BLOCK_SENTINEL = "\u200B"
private val IMAGE_MD_REGEX = Regex("""^!\[[^\]]*]\(([^)]+)\)$""")

private val MetaTypeGold = Color(0xFFD6B86C)
private val MetaTagLilac = Color(0xFFDF7AE6)

private data class BlockFocusRequest(
    val blockId: String,
    val cursorIndex: Int,
    val nonce: Long = System.nanoTime()
)

private enum class BlockKind {
    PARAGRAPH,
    H1,
    H2,
    TODO,
    BULLET,
    QUOTE,
    CODE,
    DIVIDER,
    IMAGE
}

private data class EditorBlock(
    val id: String = UUID.randomUUID().toString(),
    val kind: BlockKind = BlockKind.PARAGRAPH,
    val text: String = "",
    val checked: Boolean = false
)

private fun parseMarkdownToBlocks(
    markdown: String,
    legacyImageFileName: String? = null,
    dedupeTitle: String? = null
): List<EditorBlock> {
    val out = mutableListOf<EditorBlock>()
    var hasReferencedLegacyImage = false
    if (markdown.isNotBlank()) {
        val lines = markdown.lines()
        var i = 0
        while (i < lines.size) {
            val raw = lines[i]
            val trimmed = raw.trim()
            val imgMatch = IMAGE_MD_REGEX.matchEntire(trimmed)
            when {
                imgMatch != null -> {
                    val fname = imgMatch.groupValues[1].trim()
                    if (fname == legacyImageFileName) hasReferencedLegacyImage = true
                    out.add(EditorBlock(kind = BlockKind.IMAGE, text = fname))
                }
                trimmed.startsWith("```") -> {
                    val buf = mutableListOf<String>()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        buf.add(lines[i])
                        i++
                    }
                    out.add(EditorBlock(kind = BlockKind.CODE, text = buf.joinToString("\n")))
                }
                trimmed == "---" || trimmed == "***" -> {
                    out.add(EditorBlock(kind = BlockKind.DIVIDER, text = ""))
                }
                trimmed.startsWith("# ") -> {
                    out.add(EditorBlock(kind = BlockKind.H1, text = trimmed.removePrefix("# ")))
                }
                trimmed.startsWith("## ") -> {
                    out.add(EditorBlock(kind = BlockKind.H2, text = trimmed.removePrefix("## ")))
                }
                trimmed.startsWith("- [ ] ") -> {
                    out.add(EditorBlock(kind = BlockKind.TODO, text = trimmed.removePrefix("- [ ] "), checked = false))
                }
                trimmed.startsWith("- [x] ", ignoreCase = true) -> {
                    out.add(EditorBlock(kind = BlockKind.TODO, text = trimmed.substring(6), checked = true))
                }
                trimmed.startsWith("> ") -> {
                    out.add(EditorBlock(kind = BlockKind.QUOTE, text = trimmed.removePrefix("> ")))
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    out.add(EditorBlock(kind = BlockKind.BULLET, text = trimmed.substring(2)))
                }
                else -> {
                    if (trimmed.isNotEmpty() || out.isEmpty()) {
                        out.add(EditorBlock(kind = BlockKind.PARAGRAPH, text = raw))
                    }
                }
            }
            i++
        }
    }
    if (!legacyImageFileName.isNullOrBlank() && !hasReferencedLegacyImage) {
        out.add(0, EditorBlock(kind = BlockKind.IMAGE, text = legacyImageFileName))
    }
    // Avoid repeating the exact title text verbatim right beneath an attached image when editing
    val normTitle = dedupeTitle?.trim().orEmpty()
    if (normTitle.isNotBlank() && out.any { it.kind == BlockKind.IMAGE }) {
        val textBlocks = out.filter { it.kind != BlockKind.IMAGE && it.kind != BlockKind.DIVIDER && it.text.isNotBlank() }
        if (textBlocks.size == 1 && textBlocks.first().kind == BlockKind.PARAGRAPH &&
            textBlocks.first().text.trim().equals(normTitle, ignoreCase = true)
        ) {
            out.remove(textBlocks.first())
        }
    }
    if (out.isEmpty() || out.last().kind == BlockKind.IMAGE || out.last().kind == BlockKind.DIVIDER) {
        out.add(EditorBlock(kind = BlockKind.PARAGRAPH, text = ""))
    }
    return out
}

private fun serializeBlocksToMarkdown(blocks: List<EditorBlock>): String {
    return blocks.joinToString("\n") { b ->
        when (b.kind) {
            BlockKind.PARAGRAPH -> b.text
            BlockKind.H1 -> "# ${b.text}"
            BlockKind.H2 -> "## ${b.text}"
            BlockKind.TODO -> if (b.checked) "- [x] ${b.text}" else "- [ ] ${b.text}"
            BlockKind.BULLET -> "- ${b.text}"
            BlockKind.QUOTE -> "> ${b.text}"
            BlockKind.CODE -> "```\n${b.text}\n```"
            BlockKind.DIVIDER -> "---"
            BlockKind.IMAGE -> "![image](${b.text})"
        }
    }.trimEnd()
}

private fun quickEditorDateMillis(daysOffset: Int, hourOfDay: Int = 10): Long {
    return Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, daysOffset)
        set(Calendar.HOUR_OF_DAY, hourOfDay)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

private fun isSameCalendarDay(epochMs: Long?, daysOffset: Int): Boolean {
    if (epochMs == null) return false
    val target = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, daysOffset) }
    val candidate = Calendar.getInstance().apply { timeInMillis = epochMs }
    return target.get(Calendar.YEAR) == candidate.get(Calendar.YEAR) &&
        target.get(Calendar.DAY_OF_YEAR) == candidate.get(Calendar.DAY_OF_YEAR)
}

private enum class EditorViewMode { BLOCKS, PREVIEW }

/**
 * Minimal pitch-black Anytype-style Document Editor:
 * - Floating borderless circular top bar: (<)  (✎ Title)  (●)  (•••)
 * - Giant bold title + single clean dot-separated metadata row (Type • Space • Tag1 • Tag2 • +)
 * - Native inline image blocks right inside the document stream (between headings & text)
 * - Zero bottom formatter bar clutter; typing `/` or tapping bottom-right button inserts blocks/images
 * - 1.2s silent local-first auto-save
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NoteEditorScreen(
    item: VaultItem,
    initialPreviewMode: Boolean = false,
    activeAiModelName: String,
    spaces: List<SpaceSummary>,
    allObjects: List<VaultItem> = emptyList(),
    playbackState: AudioPlaybackState,
    onAnalyzeLocally: (String, String) -> LocalAiAnalysis,
    onFindRelated: (VaultItem) -> List<VaultItem>,
    onSave: (VaultItem, Boolean) -> Unit,
    onDelete: (VaultItem) -> Unit,
    onClose: () -> Unit,
    onCreateAiTask: (ExtractedActionItem) -> Unit,
    onOpenWikiLink: (String) -> Unit,
    onOpenRelatedItem: (VaultItem) -> Unit,
    onExportCalendar: (VaultItem) -> Unit,
    onToggleAudioPlayback: (String) -> Unit,
    onOpenVoiceCapture: () -> Unit,
    onOpenScreenshotAnnotator: (existingImageFile: String?) -> Unit
) {
    val context = LocalContext.current

    var title by remember(item.id) { mutableStateOf(item.title) }
    val blocks = remember(item.id) {
        mutableStateListOf<EditorBlock>().apply {
            addAll(parseMarkdownToBlocks(item.content, item.imageFileName, dedupeTitle = item.title))
        }
    }
    var removedImageFile by remember(item.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(item.id, item.imageFileName) {
        val img = item.imageFileName
        if (!img.isNullOrBlank() && img != removedImageFile) {
            val existingIdx = blocks.indexOfFirst { it.kind == BlockKind.IMAGE }
            if (existingIdx >= 0) {
                if (blocks[existingIdx].text != img) {
                    blocks[existingIdx] = blocks[existingIdx].copy(text = img)
                }
            } else {
                blocks.add(0, EditorBlock(kind = BlockKind.IMAGE, text = img))
            }
        }
    }
    var focusedBlockIndex by remember(item.id) { mutableIntStateOf(0) }
    var pendingFocusRequest by remember(item.id) { mutableStateOf<BlockFocusRequest?>(null) }

    var showInsertSheet by remember(item.id) { mutableStateOf(false) }
    var showOverflowMenu by remember(item.id) { mutableStateOf(false) }
    var showObjectLinkPicker by remember(item.id) { mutableStateOf(false) }
    var showInlineTagInput by remember(item.id) { mutableStateOf(false) }
    var newTagDraft by remember(item.id) { mutableStateOf("") }
    var showInNoteSearch by remember(item.id) { mutableStateOf(false) }
    var inNoteQuery by remember(item.id) { mutableStateOf("") }

    var spaceId by remember(item.id) { mutableStateOf(item.spaceId) }
    var isPinned by remember(item.id) { mutableStateOf(item.isPinned) }
    var isCompleted by remember(item.id) { mutableStateOf(item.isCompleted) }
    var dueDateMillis by remember(item.id) { mutableStateOf(item.dueDateMillis) }
    var tags by remember(item.id) {
        val initial = buildList {
            addAll(item.tags)
            if (item.type == VaultItemType.TASK && none { it.equals("task", ignoreCase = true) }) add("task")
            if (item.type == VaultItemType.PERSON && none { it.equals("kişi", ignoreCase = true) }) add("kişi")
        }
        mutableStateOf(initial)
    }
    var aiSummary by remember(item.id) { mutableStateOf(item.aiSummary) }

    val isTaskTagged = tags.any {
        it.equals("task", ignoreCase = true) ||
            it.equals("görev", ignoreCase = true) ||
            it.equals("gorev", ignoreCase = true)
    }

    var viewMode by remember(item.id, initialPreviewMode) {
        mutableStateOf(if (initialPreviewMode) EditorViewMode.PREVIEW else EditorViewMode.BLOCKS)
    }
    var showAiPanel by remember(item.id) { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showQuickDateRow by remember(item.id) { mutableStateOf(false) }

    val dateFmt = remember { SimpleDateFormat("dd MMM", Locale.ENGLISH) }
    val activeSpaceName = spaces.firstOrNull { it.spaceId == spaceId }?.name ?: "Personal"

    val inlineImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val bmp = AttachmentImageHelper.decodeUriBitmap(context, uri)
            if (bmp != null) {
                val savedFile = AttachmentImageHelper.saveAnnotatedBitmap(context, bmp)
                val insertAt = (focusedBlockIndex + 1).coerceIn(0, blocks.size)
                blocks.add(insertAt, EditorBlock(kind = BlockKind.IMAGE, text = savedFile))
                val nextTextBlock = EditorBlock(kind = BlockKind.PARAGRAPH, text = "")
                blocks.add(insertAt + 1, nextTextBlock)
                focusedBlockIndex = insertAt + 1
                pendingFocusRequest = BlockFocusRequest(nextTextBlock.id, 0)
            }
        }
    }

    fun requestFocusForBlock(blockId: String, cursorIndex: Int = -1) {
        pendingFocusRequest = BlockFocusRequest(blockId = blockId, cursorIndex = cursorIndex)
    }

    fun currentMarkdown(): String = serializeBlocksToMarkdown(blocks)

    fun firstInlineImage(): String? =
        blocks.firstOrNull { it.kind == BlockKind.IMAGE && it.text.isNotBlank() }?.text

    fun toggleNoteTaskMode() {
        if (isTaskTagged) {
            tags = tags.filterNot {
                it.equals("task", ignoreCase = true) ||
                    it.equals("görev", ignoreCase = true) ||
                    it.equals("gorev", ignoreCase = true) ||
                    it.equals("etkinlik", ignoreCase = true)
            }
            isCompleted = false
            dueDateMillis = null
        } else {
            if (tags.none { it.equals("task", ignoreCase = true) }) {
                tags = listOf("task") + tags
            }
        }
    }

    fun currentDraft(): VaultItem = item.copy(
        spaceId = spaceId,
        type = VaultItemType.NOTE,
        pageIcon = "",
        title = title,
        content = currentMarkdown(),
        imageFileName = firstInlineImage(),
        isPinned = isPinned,
        isCompleted = if (isTaskTagged) isCompleted else false,
        dueDateMillis = dueDateMillis,
        endTimeMillis = dueDateMillis?.let { it + 60 * 60 * 1000L },
        tags = tags,
        aiSummary = aiSummary,
        aiTaskTitle = if (isTaskTagged) item.aiTaskTitle else null
    )

    val mdSnapshot = serializeBlocksToMarkdown(blocks)
    val draftSignature = listOf(
        spaceId, title, mdSnapshot, isPinned, isCompleted,
        dueDateMillis, tags.joinToString(","), aiSummary
    ).hashCode()
    val initialSignature = remember(item.id) { draftSignature }
    var lastSavedSignature by remember(item.id) { mutableIntStateOf(draftSignature) }
    var hasModifiedSinceOpen by remember(item.id) { mutableStateOf(false) }
    var isSavingNow by remember(item.id) { mutableStateOf(false) }

    // 1.2s silent local-first live auto-save
    LaunchedEffect(draftSignature) {
        if (draftSignature != initialSignature) {
            hasModifiedSinceOpen = true
        }
        if (draftSignature == lastSavedSignature) return@LaunchedEffect
        val hasContent = title.isNotBlank() || mdSnapshot.isNotBlank() || item.audioFileName != null || firstInlineImage() != null
        if (!hasContent) return@LaunchedEffect
        isSavingNow = true
        delay(1200L)
        onSave(currentDraft(), false)
        lastSavedSignature = draftSignature
        isSavingNow = false
    }

    fun saveAndExit() {
        val md = currentMarkdown()
        val hasContent = title.isNotBlank() || md.isNotBlank() || item.audioFileName != null || firstInlineImage() != null
        if (hasContent && (draftSignature != lastSavedSignature || hasModifiedSinceOpen)) {
            onSave(currentDraft(), true)
        } else {
            onClose()
        }
    }

    fun insertBlockAfter(index: Int, kind: BlockKind, initialText: String = "") {
        val safeIdx = index.coerceIn(0, (blocks.size - 1).coerceAtLeast(0))
        val newBlock = EditorBlock(kind = kind, text = initialText)
        if (blocks.isEmpty()) {
            blocks.add(newBlock)
            focusedBlockIndex = 0
        } else {
            blocks.add(safeIdx + 1, newBlock)
            focusedBlockIndex = safeIdx + 1
        }
        requestFocusForBlock(newBlock.id, cursorIndex = 0)
    }

    fun handleEnterInBlock(index: Int, beforeNewline: String, afterNewline: String) {
        val cur = blocks.getOrNull(index) ?: return
        if (beforeNewline.isEmpty() && afterNewline.isEmpty() &&
            (cur.kind == BlockKind.BULLET || cur.kind == BlockKind.TODO || cur.kind == BlockKind.QUOTE)
        ) {
            blocks[index] = cur.copy(kind = BlockKind.PARAGRAPH, text = "")
            requestFocusForBlock(cur.id, cursorIndex = 0)
            return
        }
        blocks[index] = cur.copy(text = beforeNewline)
        val nextKind = when (cur.kind) {
            BlockKind.TODO -> BlockKind.TODO
            BlockKind.BULLET -> BlockKind.BULLET
            else -> BlockKind.PARAGRAPH
        }
        val nextBlock = EditorBlock(kind = nextKind, text = afterNewline)
        blocks.add(index + 1, nextBlock)
        focusedBlockIndex = index + 1
        showInsertSheet = false
        requestFocusForBlock(nextBlock.id, cursorIndex = 0)
    }

    fun handleBackspaceAtBlockStart(index: Int) {
        val cur = blocks.getOrNull(index) ?: return
        if (cur.kind != BlockKind.PARAGRAPH) {
            blocks[index] = cur.copy(kind = BlockKind.PARAGRAPH)
            requestFocusForBlock(cur.id, cursorIndex = 0)
            return
        }
        if (index > 0 && blocks.size > 1) {
            val prev = blocks[index - 1]
            if (prev.kind == BlockKind.DIVIDER || prev.kind == BlockKind.IMAGE) {
                blocks.removeAt(index - 1)
                focusedBlockIndex = (index - 1).coerceAtLeast(0)
                requestFocusForBlock(cur.id, cursorIndex = 0)
                return
            }
            val joinCursorPos = prev.text.length
            val mergedText = prev.text + cur.text
            blocks[index - 1] = prev.copy(text = mergedText)
            blocks.removeAt(index)
            focusedBlockIndex = index - 1
            requestFocusForBlock(prev.id, cursorIndex = joinCursorPos)
        }
    }

    fun applyBlockKind(kind: BlockKind) {
        val idx = focusedBlockIndex.coerceIn(0, (blocks.size - 1).coerceAtLeast(0))
        if (blocks.isEmpty()) {
            val fresh = EditorBlock(kind = kind)
            blocks.add(fresh)
            requestFocusForBlock(fresh.id, cursorIndex = 0)
        } else {
            val cur = blocks[idx]
            if (cur.kind == BlockKind.IMAGE || cur.kind == BlockKind.DIVIDER) {
                insertBlockAfter(idx, kind)
            } else {
                val cleaned = if (cur.text.trimStart().startsWith("/")) "" else cur.text
                blocks[idx] = cur.copy(kind = kind, text = cleaned)
                if (kind == BlockKind.DIVIDER) {
                    val below = EditorBlock(kind = BlockKind.PARAGRAPH)
                    blocks.add(idx + 1, below)
                    focusedBlockIndex = idx + 1
                    requestFocusForBlock(below.id, cursorIndex = 0)
                } else {
                    requestFocusForBlock(blocks[idx].id, cursorIndex = cleaned.length)
                }
            }
        }
        showInsertSheet = false
    }

    fun insertObjectLink(targetTitle: String) {
        val idx = focusedBlockIndex.coerceIn(0, (blocks.size - 1).coerceAtLeast(0))
        if (blocks.isEmpty()) {
            val fresh = EditorBlock(kind = BlockKind.PARAGRAPH, text = "[[$targetTitle]] ")
            blocks.add(fresh)
            requestFocusForBlock(fresh.id, cursorIndex = fresh.text.length)
        } else {
            val cur = blocks[idx]
            if (cur.kind == BlockKind.IMAGE || cur.kind == BlockKind.DIVIDER) {
                insertBlockAfter(idx, BlockKind.PARAGRAPH, "[[$targetTitle]] ")
            } else {
                val base = cur.text.removeSuffix("/").trimEnd()
                val updated = if (base.isEmpty()) "[[$targetTitle]] " else "$base [[$targetTitle]] "
                blocks[idx] = cur.copy(text = updated)
                requestFocusForBlock(cur.id, cursorIndex = updated.length)
            }
        }
        showObjectLinkPicker = false
    }

    fun commitNewTag() {
        val cleaned = newTagDraft.trim().removePrefix("#").replace(" ", "-")
        if (cleaned.isNotBlank() && tags.none { it.equals(cleaned, ignoreCase = true) }) {
            tags = tags + cleaned
        }
        newTagDraft = ""
        showInlineTagInput = false
    }

    BackHandler {
        when {
            showInsertSheet -> showInsertSheet = false
            showInNoteSearch -> {
                showInNoteSearch = false
                inNoteQuery = ""
            }
            else -> saveAndExit()
        }
    }

    val localAnalysis = remember(title, mdSnapshot, showAiPanel) {
        if (showAiPanel) onAnalyzeLocally(title, mdSnapshot) else null
    }
    val relatedItems = remember(item.id, title, mdSnapshot, showAiPanel) {
        if (showAiPanel) onFindRelated(currentDraft()) else emptyList()
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = dueDateMillis ?: System.currentTimeMillis())
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { picked ->
                            val cal = Calendar.getInstance().apply {
                                timeInMillis = picked
                                set(Calendar.HOUR_OF_DAY, 10)
                                set(Calendar.MINUTE, 0)
                            }
                            dueDateMillis = cal.timeInMillis
                        }
                        showDatePicker = false
                    }
                ) { Text("Select") }
            },
            dismissButton = {
                Row {
                    if (dueDateMillis != null) {
                        TextButton(onClick = { dueDateMillis = null; showDatePicker = false }) { Text("Clear") }
                    }
                    TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
                }
            }
        ) { DatePicker(state = datePickerState) }
    }

    // Minimal Link Picker Sheet
    if (showObjectLinkPicker) {
        val linkableObjects = remember(allObjects, item.id) {
            allObjects.filter { it.id != item.id && it.title.isNotBlank() }.take(30)
        }
        ModalBottomSheet(
            onDismissRequest = { showObjectLinkPicker = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Add link",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (linkableObjects.isEmpty()) {
                    Text(
                        text = "No notes to link",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        linkableObjects.forEach { obj ->
                            Surface(
                                onClick = { insertObjectLink(obj.title) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.background
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(
                                            imageVector = obj.type.vectorIcon(),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = obj.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = obj.tags.firstOrNull()?.let { "#$it" } ?: "Note",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))
            }
        }
    }

    // Clean Insert Block / Media Sheet (triggered by typing `/` or bottom-right button)
    if (showInsertSheet) {
        ModalBottomSheet(
            onDismissRequest = { showInsertSheet = false },
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                EditorInsertRow(Icons.Filled.Title, "Heading 1") { applyBlockKind(BlockKind.H1) }
                EditorInsertRow(Icons.Filled.Title, "Heading 2") { applyBlockKind(BlockKind.H2) }
                EditorInsertRow(Icons.Filled.Image, "Add image") {
                    showInsertSheet = false
                    inlineImagePicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                }
                EditorInsertRow(Icons.Filled.Screenshot, "Capture / crop screen") {
                    showInsertSheet = false
                    onSave(currentDraft(), false)
                    onOpenScreenshotAnnotator(null)
                }
                EditorInsertRow(Icons.Filled.CheckBox, "To-do") { applyBlockKind(BlockKind.TODO) }
                EditorInsertRow(Icons.Filled.FormatListBulleted, "Bullet list") { applyBlockKind(BlockKind.BULLET) }
                EditorInsertRow(Icons.Filled.Code, "Code block") { applyBlockKind(BlockKind.CODE) }
                EditorInsertRow(Icons.Filled.FormatQuote, "Quote") { applyBlockKind(BlockKind.QUOTE) }
                EditorInsertRow(Icons.Filled.Link, "Link page") {
                    showInsertSheet = false
                    showObjectLinkPicker = true
                }
                EditorInsertRow(Icons.Filled.Mic, "Voice note") {
                    showInsertSheet = false
                    onOpenVoiceCapture()
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // EXACT ANYTYPE TOP FLOATING PILL BAR: (<)  (✎ Title)  (●)  (•••)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    onClick = { saveAndExit() },
                    modifier = Modifier.testTag("editor_back_button"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(42.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // Center Title Pill (tap toggles Read / Edit preview)
                Surface(
                    onClick = {
                        viewMode = if (viewMode == EditorViewMode.BLOCKS) EditorViewMode.PREVIEW else EditorViewMode.BLOCKS
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("editor_preview_toggle"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (viewMode == EditorViewMode.BLOCKS) Icons.Filled.Edit else Icons.Filled.Visibility,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (viewMode == EditorViewMode.BLOCKS) "Edit" else "Preview",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSavingNow) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                            )
                        }
                    }
                }

                // Orange Dot Local AI Toggle
                Surface(
                    onClick = { showAiPanel = !showAiPanel },
                    modifier = Modifier.testTag("editor_local_ai_toggle"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(42.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }
                }

                // Overflow Menu (•••)
                Box {
                    Surface(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier.testTag("editor_overflow_menu"),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface
                    ) {
                        Box(
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(42.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreHoriz,
                                contentDescription = "Options",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text(if (isTaskTagged) "Convert to note" else "Convert to task") },
                            leadingIcon = { Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            onClick = { toggleNoteTaskMode(); showOverflowMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text(if (isPinned) "Unpin" else "Pin") },
                            leadingIcon = { Icon(Icons.Filled.PushPin, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            onClick = { isPinned = !isPinned; showOverflowMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Add date") },
                            leadingIcon = { Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            onClick = { showOverflowMenu = false; showDatePicker = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Export to calendar") },
                            leadingIcon = { Icon(Icons.Filled.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            onClick = { showOverflowMenu = false; onExportCalendar(currentDraft()) }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp)) },
                            onClick = { showOverflowMenu = false; onDelete(item) }
                        )
                    }
                }
            }

            // Optional In-Note Search Strip
            AnimatedVisibility(visible = showInNoteSearch) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        BasicTextField(
                            value = inNoteQuery,
                            onValueChange = { inNoteQuery = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (inNoteQuery.isEmpty()) {
                                    Text("Search in page...", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                inner()
                            }
                        )
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable {
                                    inNoteQuery = ""
                                    showInNoteSearch = false
                                }
                        )
                    }
                }
            }

            // MAIN DOCUMENT STREAM (pitch black, spacious, zero chrome noise)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Spacer(modifier = Modifier.height(6.dp))

                // GIANT BOLD PAGE TITLE (matching "MTM" in user screenshot)
                BasicTextField(
                    value = title,
                    onValueChange = { incoming ->
                        if (incoming.contains('\n')) {
                            val parts = incoming.split('\n', limit = 2)
                            title = parts[0]
                            val remainder = parts.getOrNull(1).orEmpty()
                            val firstTextIdx = blocks.indexOfFirst { it.kind != BlockKind.IMAGE && it.kind != BlockKind.DIVIDER }
                            if (firstTextIdx >= 0) {
                                if (remainder.isNotEmpty() && blocks[firstTextIdx].text.isEmpty()) {
                                    blocks[firstTextIdx] = blocks[firstTextIdx].copy(text = remainder)
                                }
                                focusedBlockIndex = firstTextIdx
                                requestFocusForBlock(blocks[firstTextIdx].id, blocks[firstTextIdx].text.length)
                            } else {
                                val b = EditorBlock(kind = BlockKind.PARAGRAPH, text = remainder)
                                blocks.add(b)
                                focusedBlockIndex = blocks.lastIndex
                                requestFocusForBlock(b.id, remainder.length)
                            }
                        } else {
                            title = incoming
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("editor_title_input"),
                    textStyle = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 31.sp,
                        lineHeight = 36.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(
                        onNext = {
                            val firstTextIdx = blocks.indexOfFirst { it.kind != BlockKind.IMAGE && it.kind != BlockKind.DIVIDER }
                            if (firstTextIdx >= 0) {
                                focusedBlockIndex = firstTextIdx
                                requestFocusForBlock(blocks[firstTextIdx].id, blocks[firstTextIdx].text.length)
                            } else {
                                val b = EditorBlock(kind = BlockKind.PARAGRAPH)
                                blocks.add(b)
                                focusedBlockIndex = blocks.lastIndex
                                requestFocusForBlock(b.id, 0)
                            }
                        }
                    ),
                    decorationBox = { inner ->
                        if (title.isEmpty()) {
                            Text(
                                text = "Title",
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontSize = 31.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                            )
                        }
                        inner()
                    }
                )

                // UNIFIED TAG-BASED INLINE METADATA STRIP:
                // NOT • [Task Toggle] • Space • Source • Date • #tag1 • #tag2 • + Etiket
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Interactive NOT <-> GÖREV Type Switcher Badge (1-tap switches between Note and Task)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (isTaskTagged) {
                            Box(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable { isCompleted = !isCompleted }
                                    .testTag("editor_task_complete_toggle"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isCompleted) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                                    contentDescription = if (isCompleted) "Completed" else "Complete task",
                                    tint = if (isCompleted) PhosphorGreen else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Surface(
                            onClick = { toggleNoteTaskMode() },
                            modifier = Modifier.testTag("editor_type_toggle_badge"),
                            shape = CircleShape,
                            color = if (isTaskTagged) {
                                if (isCompleted) PhosphorGreen.copy(alpha = 0.16f) else MetaTypeGold.copy(alpha = 0.18f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                        ) {
                            Row(
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = when {
                                        isTaskTagged && isCompleted -> "DONE"
                                        isTaskTagged -> "TASK"
                                        else -> "NOTE"
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.6.sp
                                    ),
                                    color = if (isTaskTagged && isCompleted) PhosphorGreen else MetaTypeGold
                                )
                                Icon(
                                    imageVector = Icons.Filled.SwapHoriz,
                                    contentDescription = if (isTaskTagged) "Convert to note" else "Convert to task",
                                    tint = (if (isTaskTagged && isCompleted) PhosphorGreen else MetaTypeGold).copy(alpha = 0.85f),
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }

                    Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))

                    Text(
                        text = activeSpaceName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable {
                                if (spaces.size > 1) {
                                    val idx = spaces.indexOfFirst { it.spaceId == spaceId }
                                    spaceId = spaces[(idx + 1) % spaces.size].spaceId
                                }
                            }
                    )

                    if (!item.sourceAppName.isNullOrBlank()) {
                        Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                        Text(
                            text = "Source: ${item.sourceAppName}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("editor_source_app_label")
                        )
                    }

                    dueDateMillis?.let { due ->
                        Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                        Text(
                            text = dateFmt.format(Date(due)),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MetaTypeGold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { showQuickDateRow = !showQuickDateRow }
                                .testTag("editor_due_date_chip")
                        )
                    }

                    tags.forEach { tag ->
                        Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                        Text(
                            text = "#$tag",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MetaTagLilac,
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { tags = tags.filterNot { it == tag } }
                        )
                    }

                    if (dueDateMillis == null) {
                        Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                        Text(
                            text = "+ Date",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (showQuickDateRow) MetaTypeGold else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { showQuickDateRow = !showQuickDateRow }
                                .testTag("editor_add_date_inline")
                        )
                    }

                    Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))

                    if (showInlineTagInput) {
                        BasicTextField(
                            value = newTagDraft,
                            onValueChange = { newTagDraft = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = MetaTagLilac),
                            cursorBrush = SolidColor(MetaTagLilac),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { commitNewTag() }),
                            modifier = Modifier
                                .widthIn(min = 64.dp, max = 140.dp)
                                .testTag("editor_inline_tag_input"),
                            decorationBox = { inner ->
                                if (newTagDraft.isEmpty()) {
                                    Text("tag...", style = MaterialTheme.typography.bodyMedium, color = MetaTagLilac.copy(alpha = 0.5f))
                                }
                                inner()
                            }
                        )
                    } else {
                        Text(
                            text = "+ Tag",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable { showInlineTagInput = true }
                                .testTag("editor_add_tag_inline")
                        )
                    }
                }

                // Compact Quick Date Chips row (Today / Tomorrow / Next Week / Clear + calendar picker)
                AnimatedVisibility(visible = showQuickDateRow || isTaskTagged || dueDateMillis != null) {
                    val isTodaySelected = isSameCalendarDay(dueDateMillis, 0)
                    val isTomorrowSelected = isSameCalendarDay(dueDateMillis, 1)
                    val isNextWeekSelected = isSameCalendarDay(dueDateMillis, 7)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .testTag("editor_quick_date_row"),
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        QuickDateChip(
                            label = "Today",
                            selected = isTodaySelected,
                            testTag = "editor_quick_date_today",
                            onClick = {
                                dueDateMillis = if (isTodaySelected) null else quickEditorDateMillis(0, hourOfDay = 18)
                            }
                        )
                        QuickDateChip(
                            label = "Tomorrow",
                            selected = isTomorrowSelected,
                            testTag = "editor_quick_date_tomorrow",
                            onClick = {
                                dueDateMillis = if (isTomorrowSelected) null else quickEditorDateMillis(1, hourOfDay = 10)
                            }
                        )
                        QuickDateChip(
                            label = "Next Week",
                            selected = isNextWeekSelected,
                            testTag = "editor_quick_date_next_week",
                            onClick = {
                                dueDateMillis = if (isNextWeekSelected) null else quickEditorDateMillis(7, hourOfDay = 10)
                            }
                        )
                        if (dueDateMillis != null) {
                            QuickDateChip(
                                label = "Clear",
                                selected = false,
                                isDestructive = true,
                                testTag = "editor_quick_date_clear",
                                onClick = { dueDateMillis = null }
                            )
                        }
                        Surface(
                            onClick = { showDatePicker = true },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.testTag("editor_open_full_date_picker")
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CalendarMonth,
                                    contentDescription = "Pick date",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }

                // Quick 1-tap preset tag chips (#task, #kişi, #ödeme) when adding tags
                AnimatedVisibility(visible = showInlineTagInput) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf("task", "kişi", "ödeme").filter { preset ->
                            tags.none { it.equals(preset, ignoreCase = true) }
                        }.forEach { preset ->
                            Surface(
                                onClick = {
                                    tags = tags + preset
                                    showInlineTagInput = false
                                    newTagDraft = ""
                                },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Text(
                                    text = "+ #$preset",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MetaTagLilac,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // Inline Audio Attachment Row (clean Anytype file-row look!)
                if (item.audioFileName != null) {
                    val isPlayingThis = playbackState.playingFileName == item.audioFileName && playbackState.isPlaying
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onToggleAudioPlayback(item.audioFileName) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = if (isPlayingThis) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (isPlayingThis) "Pause" else "Play",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = item.audioFileName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${item.audioDurationSec}s",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Outgoing Wiki-Links (quiet inline pills only if present)
                val outgoingWikiTitles = remember(mdSnapshot) {
                    Regex("""\[\[([^\]]+)]]""").findAll(mdSnapshot).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.distinct().toList()
                }
                if (outgoingWikiTitles.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        outgoingWikiTitles.forEach { linkTitle ->
                            Surface(
                                onClick = { onOpenWikiLink(linkTitle) },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface
                            ) {
                                Text(
                                    text = linkTitle,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }

                // Compact On-Demand Local AI Summary Card (only when orange dot tapped)
                AnimatedVisibility(visible = showAiPanel && localAnalysis != null) {
                    localAnalysis?.let { ai ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                                        Text(activeAiModelName, style = MaterialTheme.typography.titleSmall)
                                    }
                                    Text(
                                        text = "Close",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.clickable { showAiPanel = false }
                                    )
                                }
                                Text(ai.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (ai.suggestedTags.isNotEmpty()) {
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        ai.suggestedTags.forEach { t ->
                                            Surface(
                                                onClick = { if (!tags.contains(t)) tags = tags + t },
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.background
                                            ) {
                                                Text("+ $t", style = MaterialTheme.typography.labelSmall, color = MetaTagLilac, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                                            }
                                        }
                                    }
                                }
                                ai.extractedActions.take(2).forEach { act ->
                                    Surface(
                                        onClick = { onCreateAiTask(act) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.background
                                    ) {
                                        Text(
                                            text = "+ Task: ${act.title}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                                if (relatedItems.isNotEmpty()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        relatedItems.take(2).forEach { rel ->
                                            Surface(
                                                onClick = { onOpenRelatedItem(rel) },
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.background
                                            ) {
                                                Text(rel.title.take(18), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                if (viewMode == EditorViewMode.PREVIEW) {
                    MarkdownPreview(
                        markdown = mdSnapshot,
                        onToggleChecklistLine = { lineIdx ->
                            val lines = mdSnapshot.lines().toMutableList()
                            if (lineIdx in lines.indices) {
                                val line = lines[lineIdx]
                                lines[lineIdx] = when {
                                    line.trimStart().startsWith("- [ ] ") -> line.replaceFirst("- [ ] ", "- [x] ")
                                    line.trimStart().startsWith("- [x] ", true) -> line.replaceFirst(Regex("- \\[[xX]] "), "- [ ] ")
                                    else -> line
                                }
                                blocks.clear()
                                blocks.addAll(parseMarkdownToBlocks(lines.joinToString("\n")))
                            }
                        },
                        onWikiLinkClick = onOpenWikiLink
                    )
                } else {
                    // BLOCK STREAM: Headings, Inline Full-Width Images, Paragraphs, Todos, Code
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        blocks.forEachIndexed { index, block ->
                            val matchesSearch = inNoteQuery.isBlank() ||
                                block.text.contains(inNoteQuery, ignoreCase = true) ||
                                block.kind == BlockKind.IMAGE

                            if (!matchesSearch) return@forEachIndexed

                            key(block.id) {
                                val blockFocusReq = if (pendingFocusRequest?.blockId == block.id) pendingFocusRequest else null
                                if (block.kind == BlockKind.IMAGE) {
                                    InlineImageBlock(
                                        fileName = block.text,
                                        onEditImage = {
                                            onSave(currentDraft(), false)
                                            onOpenScreenshotAnnotator(block.text)
                                        },
                                        onRemoveImage = {
                                            removedImageFile = block.text
                                            blocks.removeAt(index)
                                            if (blocks.isEmpty()) blocks.add(EditorBlock())
                                            val updated = currentDraft()
                                            onSave(updated, false)
                                        }
                                    )
                                } else {
                                    AnytypeBlockRow(
                                        block = block,
                                        isFocused = focusedBlockIndex == index,
                                        pendingFocusRequest = blockFocusReq,
                                        onFocusRequestConsumed = {
                                            if (pendingFocusRequest?.nonce == blockFocusReq?.nonce) {
                                                pendingFocusRequest = null
                                            }
                                        },
                                        onFocus = { focusedBlockIndex = index },
                                        onToggleCheck = {
                                            blocks[index] = block.copy(checked = !block.checked)
                                        },
                                        onEnterSplit = { before, after ->
                                            handleEnterInBlock(index, before, after)
                                        },
                                        onTextChange = { newText ->
                                            when {
                                                block.kind == BlockKind.PARAGRAPH && newText.startsWith("# ") -> {
                                                    blocks[index] = block.copy(kind = BlockKind.H1, text = newText.removePrefix("# "))
                                                }
                                                block.kind == BlockKind.PARAGRAPH && newText.startsWith("## ") -> {
                                                    blocks[index] = block.copy(kind = BlockKind.H2, text = newText.removePrefix("## "))
                                                }
                                                block.kind == BlockKind.PARAGRAPH && (newText.startsWith("[] ") || newText.startsWith("- [ ] ")) -> {
                                                    blocks[index] = block.copy(kind = BlockKind.TODO, text = newText.removePrefix("[] ").removePrefix("- [ ] "))
                                                }
                                                block.kind == BlockKind.PARAGRAPH && newText.startsWith("- ") -> {
                                                    blocks[index] = block.copy(kind = BlockKind.BULLET, text = newText.removePrefix("- "))
                                                }
                                                block.kind == BlockKind.PARAGRAPH && newText.startsWith("> ") -> {
                                                    blocks[index] = block.copy(kind = BlockKind.QUOTE, text = newText.removePrefix("> "))
                                                }
                                                block.kind == BlockKind.PARAGRAPH && newText.trim() == "---" -> {
                                                    blocks[index] = block.copy(kind = BlockKind.DIVIDER, text = "")
                                                    insertBlockAfter(index, BlockKind.PARAGRAPH)
                                                    return@AnytypeBlockRow
                                                }
                                                else -> {
                                                    blocks[index] = block.copy(text = newText)
                                                    if (newText.trim() == "/") {
                                                        showInsertSheet = true
                                                    }
                                                }
                                            }
                                        },
                                        onBackspaceAtStart = {
                                            handleBackspaceAtBlockStart(index)
                                        },
                                        onDeleteDivider = {
                                            if (blocks.size > 1) {
                                                val prevId = blocks.getOrNull(index - 1)?.id
                                                blocks.removeAt(index)
                                                focusedBlockIndex = (index - 1).coerceAtLeast(0)
                                                if (prevId != null) requestFocusForBlock(prevId, cursorIndex = -1)
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        // Generous tap-to-continue canvas below last block
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clickable {
                                    val last = blocks.lastOrNull()
                                    if (last != null && last.kind == BlockKind.PARAGRAPH && last.text.isEmpty()) {
                                        focusedBlockIndex = blocks.lastIndex
                                        requestFocusForBlock(last.id, cursorIndex = 0)
                                    } else {
                                        insertBlockAfter(blocks.lastIndex, BlockKind.PARAGRAPH)
                                    }
                                }
                        )
                    }
                }
            }

            // MINIMAL BLOCK FORMAT STRIP (rides cleanly above keyboard / bottom bar in Edit mode)
            if (viewMode == EditorViewMode.BLOCKS) {
                val activeKind = blocks.getOrNull(focusedBlockIndex)?.kind
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("editor_block_format_strip"),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BlockFormatChip(
                            icon = Icons.Filled.CheckBox,
                            label = "To-do",
                            active = activeKind == BlockKind.TODO,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("editor_format_todo"),
                            onClick = {
                                applyBlockKind(if (activeKind == BlockKind.TODO) BlockKind.PARAGRAPH else BlockKind.TODO)
                            }
                        )
                        BlockFormatChip(
                            icon = Icons.Filled.FormatListBulleted,
                            label = "Bullet",
                            active = activeKind == BlockKind.BULLET,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("editor_format_bullet"),
                            onClick = {
                                applyBlockKind(if (activeKind == BlockKind.BULLET) BlockKind.PARAGRAPH else BlockKind.BULLET)
                            }
                        )
                        BlockFormatChip(
                            icon = Icons.Filled.Title,
                            label = when (activeKind) {
                                BlockKind.H1 -> "H1"
                                BlockKind.H2 -> "H2"
                                else -> "Heading"
                            },
                            active = activeKind == BlockKind.H1 || activeKind == BlockKind.H2,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("editor_format_heading"),
                            onClick = {
                                val next = when (activeKind) {
                                    BlockKind.H1 -> BlockKind.H2
                                    BlockKind.H2 -> BlockKind.PARAGRAPH
                                    else -> BlockKind.H1
                                }
                                applyBlockKind(next)
                            }
                        )
                        BlockFormatChip(
                            icon = Icons.Filled.Image,
                            label = "Image",
                            active = false,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("editor_format_image"),
                            onClick = {
                                inlineImagePicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                    }
                }
            }

            // CLEAN BOTTOM BAR (matching screenshot: [🔍] left, [🖼] middle, [+] right)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = { showInNoteSearch = !showInNoteSearch },
                    modifier = Modifier.testTag("editor_search_button"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(46.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Search in page",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Surface(
                    onClick = {
                        inlineImagePicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier.testTag("editor_quick_image_button"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(46.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Image,
                            contentDescription = "Add image",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Surface(
                    onClick = { showInsertSheet = true },
                    modifier = Modifier.testTag("editor_insert_block_button"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(46.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Insert block",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InlineImageBlock(
    fileName: String,
    onEditImage: () -> Unit,
    onRemoveImage: () -> Unit
) {
    val context = LocalContext.current
    val bitmap: Bitmap? = remember(fileName) {
        AttachmentImageHelper.loadAttachmentBitmap(context, fileName)
    }
    if (bitmap == null) return

    var showActions by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable { showActions = !showActions }
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Note image",
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth()
        )
        if (showActions) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    onClick = {
                        showActions = false
                        onEditImage()
                    },
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.75f)
                ) {
                    Text(
                        text = "Edit",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
                Surface(
                    onClick = {
                        showActions = false
                        onRemoveImage()
                    },
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.75f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Remove image",
                        tint = Color.White,
                        modifier = Modifier
                            .padding(6.dp)
                            .size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AnytypeBlockRow(
    block: EditorBlock,
    isFocused: Boolean,
    pendingFocusRequest: BlockFocusRequest?,
    onFocusRequestConsumed: () -> Unit,
    onFocus: () -> Unit,
    onToggleCheck: () -> Unit,
    onEnterSplit: (before: String, after: String) -> Unit,
    onTextChange: (String) -> Unit,
    onBackspaceAtStart: () -> Unit,
    onDeleteDivider: () -> Unit
) {
    if (block.kind == BlockKind.DIVIDER) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onDeleteDivider() }
                .padding(vertical = 10.dp)
        ) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
        return
    }

    val localFocusRequester = remember { FocusRequester() }
    var tfv by remember {
        mutableStateOf(
            TextFieldValue(
                text = block.text,
                selection = TextRange(block.text.length)
            )
        )
    }

    // Only sync from external structural mutations (e.g., `# ` -> H1, link insert, merge).
    // Never overwrite tfv while user's text already matches so Android IME composition stays intact.
    LaunchedEffect(block.text) {
        if (tfv.text != block.text) {
            tfv = TextFieldValue(
                text = block.text,
                selection = TextRange(block.text.length)
            )
        }
    }

    LaunchedEffect(pendingFocusRequest?.nonce) {
        val req = pendingFocusRequest ?: return@LaunchedEffect
        val targetPos = if (req.cursorIndex < 0) {
            block.text.length
        } else {
            req.cursorIndex.coerceIn(0, block.text.length)
        }
        tfv = TextFieldValue(
            text = block.text,
            selection = TextRange(targetPos)
        )
        withFrameNanos { }
        runCatching { localFocusRequester.requestFocus() }
        onFocusRequestConsumed()
    }

    val isUrl = block.text.trim().startsWith("http://") || block.text.trim().startsWith("https://")
    val baseStyle = when (block.kind) {
        BlockKind.H1 -> MaterialTheme.typography.headlineMedium.copy(
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            color = MaterialTheme.colorScheme.onBackground
        )
        BlockKind.H2 -> MaterialTheme.typography.titleLarge.copy(
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            lineHeight = 26.sp,
            color = MaterialTheme.colorScheme.onBackground
        )
        BlockKind.CODE -> MaterialTheme.typography.bodySmall.copy(
            fontFamily = FiraCodeFontFamily,
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurface
        )
        BlockKind.QUOTE -> MaterialTheme.typography.bodyLarge.copy(
            fontStyle = FontStyle.Italic,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        BlockKind.TODO -> MaterialTheme.typography.bodyLarge.copy(
            textDecoration = if (block.checked) TextDecoration.LineThrough else TextDecoration.None,
            color = if (block.checked) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground
        )
        else -> MaterialTheme.typography.bodyLarge.copy(
            fontSize = 15.5.sp,
            lineHeight = 23.sp,
            textDecoration = if (isUrl) TextDecoration.Underline else TextDecoration.None,
            color = if (isUrl) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onBackground
        )
    }

    val topExtraPad = if (block.kind == BlockKind.H1) 12.dp else if (block.kind == BlockKind.H2) 6.dp else 0.dp
    val containerModifier = when (block.kind) {
        BlockKind.CODE -> Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 12.dp, vertical = 10.dp)
        else -> Modifier
            .fillMaxWidth()
            .padding(top = topExtraPad, bottom = 2.dp)
    }

    Row(
        modifier = containerModifier,
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when (block.kind) {
            BlockKind.TODO -> {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(20.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .clickable { onToggleCheck() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (block.checked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                        contentDescription = if (block.checked) "Completed" else "Complete",
                        tint = if (block.checked) PhosphorGreen else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
            BlockKind.BULLET -> {
                Text(
                    text = "•",
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
            BlockKind.QUOTE -> {
                Box(
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .width(2.5.dp)
                        .height(18.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
            else -> Unit
        }

        BasicTextField(
            value = tfv,
            onValueChange = { incoming ->
                if (incoming.text.contains('\n') && block.kind != BlockKind.CODE) {
                    val splitIdx = incoming.text.indexOf('\n')
                    val before = incoming.text.substring(0, splitIdx)
                    val after = incoming.text.substring(splitIdx + 1).replace("\n", " ")
                    tfv = TextFieldValue(before, TextRange(before.length))
                    onEnterSplit(before, after)
                    return@BasicTextField
                }

                // Preserve incoming TextFieldValue verbatim (including IME composition) to prevent keyboard flicker
                tfv = incoming
                if (incoming.text != block.text) {
                    onTextChange(incoming.text)
                }
            },
            modifier = Modifier
                .weight(1f)
                .focusRequester(localFocusRequester)
                .onFocusChanged { if (it.isFocused) onFocus() }
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown) {
                        when (keyEvent.key) {
                            Key.Backspace -> {
                                if (tfv.selection.start == 0 && tfv.selection.end == 0) {
                                    onBackspaceAtStart()
                                    return@onPreviewKeyEvent true
                                }
                            }
                            Key.Enter -> {
                                if (block.kind != BlockKind.CODE) {
                                    val clean = tfv.text
                                    val splitAt = tfv.selection.start.coerceIn(0, clean.length)
                                    val before = clean.substring(0, splitAt)
                                    val after = clean.substring(splitAt)
                                    onEnterSplit(before, after)
                                    return@onPreviewKeyEvent true
                                }
                            }
                        }
                    }
                    false
                },
            textStyle = baseStyle,
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            decorationBox = { inner ->
                if (block.text.isEmpty() && isFocused) {
                    Text(
                        text = when (block.kind) {
                            BlockKind.H1 -> "Heading"
                            BlockKind.H2 -> "Subheading"
                            BlockKind.TODO -> "To-do"
                            BlockKind.BULLET -> "List item"
                            BlockKind.CODE -> "Code"
                            BlockKind.QUOTE -> "Quote"
                            else -> "Type or enter /"
                        },
                        style = baseStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.32f))
                    )
                }
                inner()
            }
        )
    }
}

@Composable
private fun QuickDateChip(
    label: String,
    selected: Boolean,
    testTag: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit
) {
    val bgColor = when {
        selected -> MetaTypeGold.copy(alpha = 0.2f)
        isDestructive -> MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
        else -> MaterialTheme.colorScheme.surface
    }
    val fgColor = when {
        selected -> MetaTypeGold
        isDestructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = bgColor,
        border = if (selected) {
            BorderStroke(0.8.dp, MetaTypeGold.copy(alpha = 0.65f))
        } else {
            null
        },
        modifier = Modifier.testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = fgColor,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun BlockFormatChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val bgColor = if (active) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    } else {
        MaterialTheme.colorScheme.background
    }
    val fgColor = if (active) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = bgColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fgColor,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun EditorInsertRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
