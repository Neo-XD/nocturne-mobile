package com.nocturne.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nocturne.music.data.lyrics.LimusicLyricsClient
import com.nocturne.music.data.model.Song
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.Locale

private enum class ContribTab { EDITOR, ACCOUNT }
private enum class EditorStep { TEXT, TIMING, SEND }
private enum class TimingMode { WORD, LINE }

private data class EditableWord(val text: String, val timeMs: Long? = null)
private data class EditableLine(val words: List<EditableWord>, val timeMs: Long? = null)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LimusicContributeSheet(
    currentSong: Song?,
    currentPositionMs: () -> Long,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val corner = RoundedCornerShape(5.dp)

    var activeTab by remember { mutableStateOf(ContribTab.EDITOR) }
    var step by remember { mutableStateOf(EditorStep.TEXT) }
    var timingMode by remember { mutableStateOf(TimingMode.WORD) }

    var providers by remember { mutableStateOf(LimusicLyricsClient.Providers()) }
    var account by remember { mutableStateOf<LimusicLyricsClient.Account?>(null) }
    var notes by remember { mutableStateOf<List<LimusicLyricsClient.ModerationNote>>(emptyList()) }
    var pendingAuth by remember { mutableStateOf<LimusicLyricsClient.PendingAuth?>(null) }
    var authJob by remember { mutableStateOf<Job?>(null) }

    var rawText by remember { mutableStateOf("") }
    var instrumental by remember { mutableStateOf(false) }
    val lines = remember { mutableStateListOf<EditableLine>() }
    var cursorLine by remember { mutableIntStateOf(0) }
    var cursorWord by remember { mutableIntStateOf(0) }

    var submitting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusError by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        providers = LimusicLyricsClient.providers()
        account = LimusicLyricsClient.me(context)
        if (account != null) {
            notes = LimusicLyricsClient.notes(context)
        }
    }

    fun parseTextToLines() {
        val parsed = rawText
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { line ->
                val cleaned = line.replace(Regex("^\\[\\d{2}:\\d{2}(?:\\.\\d{1,3})?\\]\\s*"), "")
                val words = cleaned.split(Regex("\\s+")).filter { it.isNotEmpty() }.map { EditableWord(it) }
                EditableLine(words = words)
            }
            .toList()
        lines.clear()
        lines.addAll(parsed)
        cursorLine = 0
        cursorWord = 0
    }

    fun buildLrcOutput(): String {
        if (instrumental) return ""
        return lines.joinToString("\n") { line ->
            val lineStart = line.timeMs ?: line.words.firstOrNull { it.timeMs != null }?.timeMs ?: 0L
            val hasWordTimes = line.words.any { it.timeMs != null }
            if (timingMode == TimingMode.WORD && hasWordTimes) {
                val body = line.words.joinToString(" ") { word ->
                    val wt = word.timeMs ?: lineStart
                    "<${formatLrcTime(wt)}>${word.text}"
                }
                "[${formatLrcTime(lineStart)}] $body"
            } else {
                val body = line.words.joinToString(" ") { it.text }
                "[${formatLrcTime(lineStart)}] $body"
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            authJob?.cancel()
            onDismiss()
        },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF0C0C0C),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header + Desktop-style Contrib Tab Switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Contribute & Sync",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = currentSong?.let { "${it.title} · ${it.artist}" } ?: "Powered by Limusic",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier
                        .clip(corner)
                        .background(Color(0xFF171717))
                        .border(0.75.dp, Color.White.copy(alpha = 0.12f), corner)
                        .padding(2.dp),
                ) {
                    ContribTabPill(
                        label = "Editor",
                        selected = activeTab == ContribTab.EDITOR,
                        onClick = { activeTab = ContribTab.EDITOR },
                    )
                    ContribTabPill(
                        label = "Account",
                        selected = activeTab == ContribTab.ACCOUNT,
                        onClick = { activeTab = ContribTab.ACCOUNT },
                    )
                }
            }

            if (activeTab == ContribTab.EDITOR) {
                // Desktop-matched step indicator: 1 Text · 2 Timing · 3 Send
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(corner)
                        .background(Color(0xFF151515))
                        .border(0.75.dp, Color.White.copy(alpha = 0.10f), corner)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StepChip(num = 1, label = "Text", active = step == EditorStep.TEXT, done = step.ordinal > 0) {
                        step = EditorStep.TEXT
                    }
                    StepChip(num = 2, label = "Timing", active = step == EditorStep.TIMING, done = step.ordinal > 1) {
                        if (!instrumental && lines.isEmpty() && rawText.isNotBlank()) parseTextToLines()
                        step = EditorStep.TIMING
                    }
                    StepChip(num = 3, label = "Send", active = step == EditorStep.SEND, done = false) {
                        if (!instrumental && lines.isEmpty() && rawText.isNotBlank()) parseTextToLines()
                        step = EditorStep.SEND
                    }
                }

                when (step) {
                    EditorStep.TEXT -> {
                        Text(
                            text = "Give this song word-by-word lyrics",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(corner)
                                .background(Color(0xFF171717))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Mark as instrumental", style = MaterialTheme.typography.bodyMedium, color = Color.White)
                            IosSwitch(checked = instrumental, onCheckedChange = { instrumental = it })
                        }
                        if (!instrumental) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        clipboard.getText()?.text?.let { rawText = it }
                                    },
                                    shape = corner,
                                ) {
                                    Icon(Icons.Rounded.ContentPaste, null, Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Paste text")
                                }
                            }
                            OutlinedTextField(
                                value = rawText,
                                onValueChange = { rawText = it },
                                placeholder = { Text("Paste or type lyrics, one line per row...") },
                                minLines = 6,
                                maxLines = 12,
                                shape = corner,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            val lineCount = rawText.lineSequence().count { it.isNotBlank() }
                            Text(
                                text = "$lineCount lines ready",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.55f),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Button(
                                onClick = {
                                    if (instrumental) {
                                        step = EditorStep.SEND
                                    } else {
                                        parseTextToLines()
                                        step = EditorStep.TIMING
                                    }
                                },
                                enabled = instrumental || rawText.isNotBlank(),
                                shape = corner,
                            ) {
                                Text(if (instrumental) "Next: Send" else "Next: Timing")
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(16.dp))
                            }
                        }
                    }

                    EditorStep.TIMING -> {
                        val activeLine = lines.getOrNull(cursorLine)
                        val timedLines = lines.count { it.timeMs != null || it.words.any { w -> w.timeMs != null } }
                        val progress = if (lines.isEmpty()) 0f else timedLines.toFloat() / lines.size.toFloat()

                        // Mode toggle (Word vs Line)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Timing mode", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.7f))
                            Row(
                                modifier = Modifier
                                    .clip(corner)
                                    .background(Color(0xFF171717))
                                    .padding(2.dp),
                            ) {
                                ContribTabPill(
                                    label = "Word-by-word",
                                    selected = timingMode == TimingMode.WORD,
                                    onClick = { timingMode = TimingMode.WORD },
                                )
                                ContribTabPill(
                                    label = "Line-by-line",
                                    selected = timingMode == TimingMode.LINE,
                                    onClick = { timingMode = TimingMode.LINE },
                                )
                            }
                        }

                        // Song map progress bar
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Song map", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f))
                                Text(
                                    "$timedLines / ${lines.size} lines timed",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF4ADE80),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.White.copy(alpha = 0.12f)),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                                        .height(8.dp)
                                        .background(Color(0xFF22C55E)),
                                )
                            }
                        }

                        // Active line & word highlight card
                        Surface(
                            shape = corner,
                            color = Color(0xFF171717),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(0.75.dp, Color.White.copy(alpha = 0.12f), corner),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (activeLine != null) {
                                    Text(
                                        text = "Line ${cursorLine + 1} of ${lines.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White.copy(alpha = 0.52f),
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        activeLine.words.forEachIndexed { idx, w ->
                                            val isCurrent = timingMode == TimingMode.WORD && idx == cursorWord
                                            val isTimed = w.timeMs != null
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(
                                                        when {
                                                            isCurrent -> Color.White
                                                            isTimed -> Color(0xFF163826)
                                                            else -> Color.White.copy(alpha = 0.08f)
                                                        },
                                                    )
                                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                            ) {
                                                Text(
                                                    text = w.text,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.Medium,
                                                    color = when {
                                                        isCurrent -> Color(0xFF070707)
                                                        isTimed -> Color(0xFF4ADE80)
                                                        else -> Color.White
                                                    },
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Text("All lines timed!", color = Color(0xFF4ADE80), fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        // Touch-friendly big thumb TAP button + Again / Next line
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (timingMode == TimingMode.WORD && cursorWord > 0) {
                                        cursorWord -= 1
                                    } else if (cursorLine > 0) {
                                        cursorLine -= 1
                                        cursorWord = (lines[cursorLine].words.lastIndex).coerceAtLeast(0)
                                    }
                                },
                                shape = corner,
                                modifier = Modifier.weight(1f).height(52.dp),
                            ) {
                                Icon(Icons.Rounded.Replay, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Again")
                            }
                            Button(
                                onClick = {
                                    val now = currentPositionMs().coerceAtLeast(0L)
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val line = lines.getOrNull(cursorLine) ?: return@Button
                                    if (timingMode == TimingMode.WORD) {
                                        val updatedWords = line.words.toMutableList()
                                        val w = updatedWords.getOrNull(cursorWord)
                                        if (w != null) {
                                            updatedWords[cursorWord] = w.copy(timeMs = now)
                                            lines[cursorLine] = line.copy(
                                                words = updatedWords,
                                                timeMs = line.timeMs ?: now,
                                            )
                                        }
                                        if (cursorWord < line.words.lastIndex) {
                                            cursorWord += 1
                                        } else if (cursorLine < lines.lastIndex) {
                                            cursorLine += 1
                                            cursorWord = 0
                                        }
                                    } else {
                                        lines[cursorLine] = line.copy(timeMs = now)
                                        if (cursorLine < lines.lastIndex) {
                                            cursorLine += 1
                                            cursorWord = 0
                                        }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF070707)),
                                shape = corner,
                                modifier = Modifier.weight(1.8f).height(52.dp),
                            ) {
                                Icon(Icons.Rounded.TouchApp, null, Modifier.size(20.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("TAP TO TIME", fontWeight = FontWeight.ExtraBold)
                            }
                            OutlinedButton(
                                onClick = {
                                    if (cursorLine < lines.lastIndex) {
                                        cursorLine += 1
                                        cursorWord = 0
                                    }
                                },
                                shape = corner,
                                modifier = Modifier.weight(1f).height(52.dp),
                            ) {
                                Icon(Icons.Rounded.SkipNext, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Next")
                            }
                        }

                        // Compact line list with timed checkmarks
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            lines.forEachIndexed { idx, line ->
                                val timed = line.timeMs != null || line.words.any { it.timeMs != null }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(corner)
                                        .background(if (idx == cursorLine) Color.White.copy(alpha = 0.10f) else Color.Transparent)
                                        .clickable {
                                            cursorLine = idx
                                            cursorWord = 0
                                        }
                                        .padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = line.words.joinToString(" ") { it.text },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (idx == cursorLine) Color.White else Color.White.copy(alpha = 0.65f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (timed) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Timed",
                                            tint = Color(0xFF4ADE80),
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            TextButton(onClick = { step = EditorStep.TEXT }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Edit text")
                            }
                            Button(onClick = { step = EditorStep.SEND }, shape = corner) {
                                Text("Preview & Send")
                                Spacer(Modifier.width(6.dp))
                                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(16.dp))
                            }
                        }
                    }

                    EditorStep.SEND -> {
                        val lrcOutput = remember(lines.size, instrumental, timingMode) { buildLrcOutput() }
                        val playableSong = currentSong?.takeIf { it.localUri == null && it.videoId.isNotBlank() }

                        Text(
                            text = if (instrumental) "Submit as Instrumental" else "Preview generated LRC",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        )

                        if (!instrumental) {
                            Surface(
                                shape = corner,
                                color = Color(0xFF141414),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(0.75.dp, Color.White.copy(alpha = 0.10f), corner),
                            ) {
                                Text(
                                    text = lrcOutput.ifBlank { "No timed lines yet." },
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = Color.White.copy(alpha = 0.82f),
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }

                        statusMessage?.let { msg ->
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (statusError) MaterialTheme.colorScheme.error else Color(0xFF4ADE80),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            TextButton(onClick = { step = if (instrumental) EditorStep.TEXT else EditorStep.TIMING }) {
                                Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Back")
                            }
                            Button(
                                onClick = {
                                    if (playableSong == null) {
                                        statusError = true
                                        statusMessage = "Play a YouTube Music track to submit lyrics."
                                        return@Button
                                    }
                                    submitting = true
                                    statusMessage = null
                                    scope.launch {
                                        val durationSec = playableSong.durationText
                                            ?.split(':')
                                            ?.mapNotNull { it.trim().toLongOrNull() }
                                            ?.let { parts ->
                                                when (parts.size) {
                                                    2 -> (parts[0] * 60 + parts[1]).toDouble()
                                                    3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]).toDouble()
                                                    else -> null
                                                }
                                            }
                                        val res = LimusicLyricsClient.submitLrc(
                                            context = context,
                                            videoId = playableSong.videoId,
                                            title = playableSong.title,
                                            artist = playableSong.artist,
                                            album = playableSong.albumName,
                                            durationSec = durationSec,
                                            lrcText = lrcOutput,
                                            instrumental = instrumental,
                                        )
                                        submitting = false
                                        when (res) {
                                            is LimusicLyricsClient.SubmitResult.Published -> {
                                                statusError = false
                                                statusMessage = "Published live (revision #${res.revision})!"
                                                notes = LimusicLyricsClient.notes(context)
                                            }
                                            is LimusicLyricsClient.SubmitResult.Pending -> {
                                                statusError = false
                                                statusMessage = "Submitted for moderation (revision #${res.revision})."
                                                notes = LimusicLyricsClient.notes(context)
                                            }
                                            is LimusicLyricsClient.SubmitResult.Failed -> {
                                                statusError = true
                                                statusMessage = res.detail ?: "Failed (${res.code})"
                                            }
                                        }
                                    }
                                },
                                enabled = !submitting && (instrumental || lrcOutput.isNotBlank()),
                                shape = corner,
                            ) {
                                Text(if (submitting) "Sending…" else "Send lyrics")
                            }
                        }
                    }
                }
            } else {
                // Account & Moderation Notes (Contrib tab)
                Surface(
                    shape = corner,
                    color = Color(0xFF171717),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "YOUR ACCOUNT",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.55f),
                        )
                        val acct = account
                        if (acct != null && !acct.anonymous && !acct.handle.isNullOrBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    Text("@${acct.handle}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
                                    Text(
                                        "Score: ${acct.score}${if (acct.trusted) " · Trusted" else ""}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.6f),
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        scope.launch {
                                            LimusicLyricsClient.signOut(context)
                                            account = null
                                            notes = emptyList()
                                        }
                                    },
                                ) { Text("Sign out") }
                            }
                        } else if (pendingAuth != null) {
                            val pending = pendingAuth!!
                            Text("Confirm in browser with code:", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.7f))
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(pending.code, style = MaterialTheme.typography.titleLarge, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                TextButton(onClick = { authJob?.cancel(); pendingAuth = null }) { Text("Cancel") }
                            }
                        } else {
                            Text(
                                "Contributing works anonymously by default, or link Discord/GitHub for credit.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.6f),
                            )
                            val available = providers.providers.ifEmpty { listOf("discord", "github") }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                available.forEach { provider ->
                                    OutlinedButton(
                                        shape = corner,
                                        onClick = {
                                            authJob?.cancel()
                                            authJob = scope.launch {
                                                val pending = LimusicLyricsClient.startSignIn(context, provider)
                                                pendingAuth = pending
                                                if (pending != null) {
                                                    val signed = LimusicLyricsClient.pollSignIn(context, pending)
                                                    pendingAuth = null
                                                    if (signed != null) {
                                                        account = signed
                                                        notes = LimusicLyricsClient.notes(context)
                                                    }
                                                }
                                            }
                                        },
                                    ) {
                                        Text(provider.replaceFirstChar { it.uppercase() })
                                    }
                                }
                            }
                        }
                    }
                }

                if (notes.isNotEmpty()) {
                    HorizontalDivider(color = Color.White.copy(alpha = 0.10f))
                    Text("MODERATION HISTORY", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.55f))
                    notes.take(15).forEach { note ->
                        val badgeColor = when (note.verdict.lowercase()) {
                            "approve" -> Color(0xFF10B981)
                            "reject", "takedown" -> Color(0xFFEF4444)
                            else -> Color(0xFFF59E0B)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(corner)
                                .background(Color(0xFF171717))
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(note.title.ifBlank { note.videoId }, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                                if (note.artist.isNotBlank()) {
                                    Text(note.artist, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.6f))
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(badgeColor.copy(alpha = 0.16f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            ) {
                                Text(note.verdict.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall, color = badgeColor, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContribTabPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) Color(0xFF070707) else Color.White.copy(alpha = 0.7f),
        )
    }
}

@Composable
private fun StepChip(num: Int, label: String, active: Boolean, done: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(
                    when {
                        active -> Color.White
                        done -> Color(0xFF22C55E)
                        else -> Color.White.copy(alpha = 0.14f)
                    },
                ),
        ) {
            if (done && !active) {
                Icon(Icons.Rounded.Check, null, tint = Color(0xFF070707), modifier = Modifier.size(12.dp))
            } else {
                Text(
                    text = num.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    fontWeight = FontWeight.Bold,
                    color = if (active) Color(0xFF070707) else Color.White,
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) Color.White else Color.White.copy(alpha = 0.56f),
        )
    }
}

private fun formatLrcTime(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val mins = safe / 60_000
    val secs = (safe % 60_000) / 1000
    val cs = (safe % 1000) / 10
    return String.format(Locale.US, "%02d:%02d.%02d", mins, secs, cs)
}
