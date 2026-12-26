package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ai.LocalAiEngine
import com.example.ai.RemoteVisionAiClient
import com.example.data.local.RemoteAiConfig
import com.example.model.VaultItem
import com.example.ui.startOfDayMillis
import com.example.ui.theme.DotDisplayFontFamily
import com.example.ui.theme.FiraCodeFontFamily
import com.example.ui.theme.PhosphorGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private const val DIGEST_PROMPT_LABEL = "Today & This Week"
private const val DIGEST_QUERY_TEXT =
    "Summarize my notes added today and this week, pending tasks, and top topics in concise bullet points."

data class AskChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val isUser: Boolean,
    val text: String,
    val citedItems: List<VaultItem> = emptyList(),
    val usedRemoteAi: Boolean = false,
    val isDigest: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskNetNotScreen(
    allItems: List<VaultItem>,
    remoteConfig: RemoteAiConfig,
    onOpenItem: (VaultItem) -> Unit,
    onOpenAiSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val trLocale = remember { Locale.forLanguageTag("tr") }
    val dateFmt = remember { SimpleDateFormat("dd MMM HH:mm", Locale.ENGLISH) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val messages = remember { mutableStateListOf<AskChatMessage>() }
    var draft by remember { mutableStateOf("") }
    var isThinking by remember { mutableStateOf(false) }

    val activeItems = remember(allItems) {
        allItems.filter { !it.isDeleted }
    }

    LaunchedEffect(messages.size, isThinking) {
        val target = messages.size + (if (isThinking) 1 else 0)
        if (target > 0) {
            listState.animateScrollToItem((target - 1).coerceAtLeast(0))
        }
    }

    val sendQuery: (String, Boolean) -> Unit = { rawQuery, isDigest ->
        val displayPrompt = if (isDigest) DIGEST_PROMPT_LABEL else rawQuery.trim()
        val effectiveQuery = if (isDigest) DIGEST_QUERY_TEXT else rawQuery.trim()
        if (effectiveQuery.isNotBlank() && !isThinking) {
            messages.add(
                AskChatMessage(
                    isUser = true,
                    text = displayPrompt,
                    isDigest = isDigest
                )
            )
            if (!isDigest) draft = ""
            isThinking = true

            scope.launch {
                val cited = withContext(Dispatchers.Default) {
                    if (isDigest) {
                        selectDigestItems(activeItems)
                    } else {
                        retrieveRelevantItems(effectiveQuery, activeItems, trLocale, limit = 5)
                    }
                }
                val contextText = withContext(Dispatchers.Default) {
                    buildRagContext(cited, dateFmt)
                }

                val remoteReply = if (remoteConfig.isConfigured && (cited.isNotEmpty() || isDigest)) {
                    RemoteVisionAiClient.chatWithRag(
                        config = remoteConfig,
                        userQuery = effectiveQuery,
                        contextText = contextText
                    )
                } else {
                    null
                }

                val finalReply = remoteReply ?: withContext(Dispatchers.Default) {
                    buildLocalExtractiveAnswer(
                        query = effectiveQuery,
                        allItems = activeItems,
                        cited = cited,
                        isDigest = isDigest,
                        trLocale = trLocale,
                        dateFmt = dateFmt
                    )
                }

                messages.add(
                    AskChatMessage(
                        isUser = false,
                        text = finalReply,
                        citedItems = cited,
                        usedRemoteAi = remoteReply != null,
                        isDigest = isDigest
                    )
                )
                isThinking = false
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .imePadding()
            .testTag("ask_netnot_screen")
    ) {
        // Subtle status pill showing active RAG engine (Remote AI vs Local Offline Extractive)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onOpenAiSettings,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                if (remoteConfig.isConfigured) PhosphorGreen
                                else MaterialTheme.colorScheme.primary
                            )
                    )
                    Text(
                        text = if (remoteConfig.isConfigured) {
                            "${remoteConfig.provider.labelTr} · ${remoteConfig.modelName.trim()}"
                        } else {
                            "Local summary · ${activeItems.size} notes"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FiraCodeFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                onClick = onOpenAiSettings,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface
            ) {
                Box(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = "AI settings",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Chat Feed
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (messages.isEmpty()) {
                item {
                    AskWelcomeCard(
                        totalNotes = activeItems.size,
                        hasRemoteAi = remoteConfig.isConfigured,
                        onQuickPrompt = { prompt, isDigest -> sendQuery(prompt, isDigest) }
                    )
                }
            } else {
                items(messages, key = { it.id }) { msg ->
                    AskMessageBubble(
                        message = msg,
                        onOpenItem = onOpenItem
                    )
                }
            }

            if (isThinking) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 1.8.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = if (remoteConfig.isConfigured) "Searching notes & thinking..." else "Searching notes...",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Prompt Strip (includes 1-tap Blinko AI Digest chip)
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Surface(
                    onClick = { sendQuery(DIGEST_PROMPT_LABEL, true) },
                    enabled = !isThinking,
                    modifier = Modifier.testTag("ask_digest_chip"),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .padding(horizontal = 13.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DateRange,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = DIGEST_PROMPT_LABEL,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            item {
                QuickPromptChip(
                    label = "Pending tasks",
                    enabled = !isThinking,
                    onClick = { sendQuery("What are my pending tasks and due dates?", false) }
                )
            }
            item {
                QuickPromptChip(
                    label = "Bills & payments",
                    enabled = !isThinking,
                    onClick = { sendQuery("What's in my bills, statements, and payment notes?", false) }
                )
            }
        }

        // Nothing-style Pill Input Bar
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            shape = RoundedCornerShape(30.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    if (draft.isEmpty()) {
                        Text(
                            text = "Ask your notes...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                        )
                    }
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .testTag("ask_input_field"),
                        maxLines = 4,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = { sendQuery(draft, false) }
                        )
                    )
                }

                val canSend = draft.isNotBlank() && !isThinking
                Surface(
                    onClick = { if (canSend) sendQuery(draft, false) },
                    enabled = canSend,
                    modifier = Modifier.testTag("ask_send_button"),
                    shape = CircleShape,
                    color = if (canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background
                ) {
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(44.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ArrowUpward,
                            contentDescription = "Send",
                            tint = if (canSend) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickPromptChip(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .padding(horizontal = 13.dp, vertical = 8.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskWelcomeCard(
    totalNotes: Int,
    hasRemoteAi: Boolean,
    onQuickPrompt: (String, Boolean) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "ASK NOTES",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = DotDisplayFontFamily,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.4.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = if (hasRemoteAi) {
                    "Top 5 matches from your $totalNotes notes are sent as context to your configured external AI model."
                } else {
                    "Searches your $totalNotes notes on-device. Add an external AI in Settings for richer answers."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    onClick = { onQuickPrompt(DIGEST_PROMPT_LABEL, true) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = DIGEST_PROMPT_LABEL,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                }

                Surface(
                    onClick = { onQuickPrompt("What's in my recent screenshots?", false) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Text(
                        text = "Recent screenshots",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AskMessageBubble(
    message: AskChatMessage,
    onOpenItem: (VaultItem) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (message.isUser) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            modifier = Modifier.widthIn(max = if (message.isUser) 280.dp else 360.dp),
            shape = RoundedCornerShape(
                topStart = 20.dp,
                topEnd = 20.dp,
                bottomStart = if (message.isUser) 20.dp else 6.dp,
                bottomEnd = if (message.isUser) 6.dp else 20.dp
            ),
            color = if (message.isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
            border = if (message.isUser) null else BorderStroke(
                0.75.dp,
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            )
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!message.isUser) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoAwesome,
                            contentDescription = null,
                            tint = if (message.usedRemoteAi) PhosphorGreen else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = when {
                                message.isDigest && message.usedRemoteAi -> "DIGEST · EXTERNAL AI"
                                message.isDigest -> "DIGEST · LOCAL"
                                message.usedRemoteAi -> "RAG · EXTERNAL AI"
                                else -> "RAG · LOCAL"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FiraCodeFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = if (message.isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                )
            }
        }

        if (!message.isUser && message.citedItems.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, top = 2.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = "SOURCES",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FiraCodeFontFamily,
                        letterSpacing = 1.2.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    message.citedItems.forEach { cited ->
                        Surface(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onOpenItem(cited) }
                                .testTag("ask_source_chip_${cited.id}"),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                0.75.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = if (cited.isTaskNote) Icons.Filled.CheckBox else Icons.Filled.Description,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = cited.displayHeadline.take(28),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun retrieveRelevantItems(
    query: String,
    items: List<VaultItem>,
    trLocale: Locale,
    limit: Int = 5
): List<VaultItem> {
    if (items.isEmpty()) return emptyList()
    val semanticMatches = LocalAiEngine.semanticSearch(query, items)
    val semanticRankMap = semanticMatches.mapIndexed { idx, item -> item.id to (semanticMatches.size - idx) }.toMap()

    val tokens = query.lowercase(trLocale)
        .split(Regex("[^\\p{L}0-9]+"))
        .filter { it.length >= 2 }
        .distinct()

    val scored = items.map { item ->
        val title = item.title.lowercase(trLocale)
        val content = item.content.lowercase(trLocale)
        val ocr = item.ocrText.orEmpty().lowercase(trLocale)
        val aiDetails = item.aiDetailLines.joinToString(" ").lowercase(trLocale)
        val aiSummary = item.aiSummary.orEmpty().lowercase(trLocale)
        val tagsText = item.tags.joinToString(" ").lowercase(trLocale)
        val sourceApp = item.sourceAppName.orEmpty().lowercase(trLocale)

        var keywordScore = 0.0
        for (tok in tokens) {
            if (title.contains(tok)) keywordScore += 3.0
            if (tagsText.contains(tok)) keywordScore += 2.2
            if (sourceApp.contains(tok)) keywordScore += 2.0
            if (aiDetails.contains(tok) || aiSummary.contains(tok)) keywordScore += 1.8
            if (ocr.contains(tok)) keywordScore += 1.6
            if (content.contains(tok)) keywordScore += 1.4
        }

        // Light recency / domain boost for common natural English & Turkish prompts
        val lowerQ = query.lowercase(trLocale)
        if ((lowerQ.contains("görev") || lowerQ.contains("gorev") || lowerQ.contains("task")) && item.isTaskNote) {
            keywordScore += 4.0
        }
        if ((lowerQ.contains("ekran") || lowerQ.contains("görsel") || lowerQ.contains("gorsel") ||
                lowerQ.contains("screenshot") || lowerQ.contains("image")) && item.hasImageAttachment
        ) {
            keywordScore += 3.5
        }
        if ((lowerQ.contains("fatura") || lowerQ.contains("ödeme") || lowerQ.contains("odeme") || lowerQ.contains("ekstre") ||
                lowerQ.contains("bill") || lowerQ.contains("payment") || lowerQ.contains("statement") || lowerQ.contains("receipt")) &&
            (tagsText.contains("finans") || tagsText.contains("ödeme") || tagsText.contains("finance") ||
                tagsText.contains("payment") || aiDetails.contains("borç") || ocr.contains("tl"))
        ) {
            keywordScore += 3.5
        }

        val semBoost = (semanticRankMap[item.id] ?: 0) * 0.65
        item to (keywordScore + semBoost)
    }.filter { it.second > 0.0 }
        .sortedWith(compareByDescending<Pair<VaultItem, Double>> { it.second }.thenByDescending { it.first.updatedAt })
        .take(limit)
        .map { it.first }

    return scored.ifEmpty {
        items.sortedByDescending { it.updatedAt }.take(limit)
    }
}

private fun selectDigestItems(items: List<VaultItem>): List<VaultItem> {
    if (items.isEmpty()) return emptyList()
    val weekStart = System.currentTimeMillis() - 7L * 24L * 60L * 60L * 1000L
    val recent = items.filter { it.updatedAt >= weekStart || it.createdAt >= weekStart }
        .sortedWith(compareByDescending<VaultItem> { it.isTaskNote && !it.isCompleted }.thenByDescending { it.updatedAt })
    return (recent.ifEmpty { items.sortedByDescending { it.updatedAt } }).take(8)
}

private fun buildRagContext(items: List<VaultItem>, dateFmt: SimpleDateFormat): String {
    if (items.isEmpty()) return "No notes saved yet."
    return items.joinToString("\n\n") { item ->
        buildString {
            appendLine("Title: ${item.displayHeadline}")
            appendLine("Date: ${dateFmt.format(Date(item.updatedAt))}")
            if (!item.sourceAppName.isNullOrBlank()) appendLine("Source: ${item.sourceAppName}")
            if (item.tags.isNotEmpty()) appendLine("Tags: ${item.tags.joinToString(", ") { "#$it" }}")
            if (item.isTaskNote) {
                val status = if (item.isCompleted) "Done" else "Pending"
                val due = item.dueDateMillis?.let { " · Due: ${dateFmt.format(Date(it))}" }.orEmpty()
                appendLine("Task: $status$due")
            }
            val noteBody = item.userNoteText
            if (noteBody.isNotBlank()) appendLine("Note: ${noteBody.take(400)}")
            if (item.aiDetailLines.isNotEmpty()) {
                appendLine("Details: ${item.aiDetailLines.take(5).joinToString(" | ")}")
            } else if (!item.aiSummary.isNullOrBlank()) {
                appendLine("Summary: ${item.aiSummary.take(300)}")
            }
            val ocr = item.ocrText?.trim().orEmpty()
            if (ocr.isNotBlank()) appendLine("OCR: ${ocr.take(400)}")
        }.trim()
    }
}

private fun buildLocalExtractiveAnswer(
    query: String,
    allItems: List<VaultItem>,
    cited: List<VaultItem>,
    isDigest: Boolean,
    trLocale: Locale,
    dateFmt: SimpleDateFormat
): String {
    if (allItems.isEmpty()) {
        return "No notes yet. Capture a note or screenshot and I can answer questions about it here."
    }

    if (isDigest) {
        val todayStart = startOfDayMillis(System.currentTimeMillis())
        val weekStart = todayStart - 6L * 24L * 60L * 60L * 1000L
        val todayItems = allItems.filter { it.updatedAt >= todayStart || it.createdAt >= todayStart }
        val weekItems = allItems.filter { it.updatedAt >= weekStart || it.createdAt >= weekStart }
        val pendingTasks = allItems.filter { it.isTaskNote && !it.isCompleted }
            .sortedBy { it.dueDateMillis ?: Long.MAX_VALUE }
        val topTags = weekItems.ifEmpty { allItems }
            .flatMap { it.tags }
            .filterNot { it.startsWith("koleksiyon:", ignoreCase = true) }
            .groupingBy { it.lowercase(trLocale) }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(5)

        return buildString {
            appendLine("Today: ${todayItems.size} · This week: ${weekItems.size} · Open tasks: ${pendingTasks.size}")
            if (todayItems.isNotEmpty()) {
                appendLine()
                appendLine("TODAY")
                todayItems.take(4).forEach { item ->
                    appendLine("• ${item.displayHeadline}")
                }
            }
            if (pendingTasks.isNotEmpty()) {
                appendLine()
                appendLine("OPEN TASKS")
                pendingTasks.take(4).forEach { task ->
                    val dueStr = task.dueDateMillis?.let { " (${dateFmt.format(Date(it))})" }.orEmpty()
                    appendLine("• ${task.displayTaskTitle}$dueStr")
                }
            }
            if (topTags.isNotEmpty()) {
                appendLine()
                appendLine("TOP TOPICS")
                append(topTags.joinToString("  ") { "#${it.key} (${it.value})" })
            }
        }.trim()
    }

    if (cited.isEmpty()) {
        return "No notes matched \"$query\"."
    }

    return buildString {
        appendLine("Summary from top ${cited.size} notes:")
        appendLine()
        cited.forEach { item ->
            val snippet = when {
                item.aiDetailLines.isNotEmpty() -> item.aiDetailLines.take(2).joinToString(" · ")
                !item.aiSummary.isNullOrBlank() -> item.aiSummary.take(140)
                item.userNoteText.isNotBlank() -> item.userNoteText.take(140)
                !item.ocrText.isNullOrBlank() -> item.ocrText.take(140)
                else -> dateFmt.format(Date(item.updatedAt))
            }.replace('\n', ' ')
            appendLine("• ${item.displayHeadline}: $snippet")
        }
    }.trim()
}
