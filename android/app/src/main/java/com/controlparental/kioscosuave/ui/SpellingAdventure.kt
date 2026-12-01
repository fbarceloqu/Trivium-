package com.controlparental.kioscosuave.ui

import android.util.Log

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import com.controlparental.kioscosuave.SpellingLetters
import com.controlparental.kioscosuave.SpellingAudio
import com.controlparental.kioscosuave.EducationalImages
import com.controlparental.kioscosuave.BuildConfig
import com.controlparental.kioscosuave.TtsManager

private val adventureInk = Color(0xFF283E4D)

/** A persistent scene; the parent owns grading, memory, confirmation and progression. */
@Composable
internal fun SpellingAdventure(
    roundKey: Any,
    question: String,
    word: String,
    options: List<String>,
    building: Boolean,
    answer: String,
    result: Boolean?,
    imageRes: Int?,
    onSelection: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val m = LocalMetrics.current
    val ctx = LocalContext.current
    val round = remember(roundKey) { SpellingAdventureRound(word, question, options, building) }
    val selected = remember(roundKey) { mutableStateListOf<Int>() }
    DisposableEffect(Unit) { onDispose { SpellingAudio.stop() } }
    LaunchedEffect(result) { if (result != null) SpellingAudio.stop() }
    val scroll = rememberScrollState()
    LaunchedEffect(roundKey) {
        SpellingAudio.stop()
        scroll.scrollTo(0)
        TtsManager.speak(ctx, round.speech, english = true, requireLanguage = true)
    }
    val choose: (Int, String) -> Unit = choose@{ index, label ->
        if (result != null || round.choices.getOrNull(index) != label) return@choose
        if (building) {
            if (index in selected || selected.size >= word.length) return@choose
            selected.add(index)
        } else {
            selected.clear()
            selected.add(index)
        }
        onSelection(round.selection(selected))
        if (BuildConfig.DEBUG) Log.d("WordQuestAudio", "Tile ${index + 1} plays $label")
        val letter = label.singleOrNull()?.takeIf { it.isLetter() }
        if (letter != null) SpellingAudio.play(ctx, letter)
        else SpellingAudio.playWord(ctx, label)
    }

    Box(modifier.clip(RoundedCornerShape(m.corner.dp))) {
        AdventureBackdrop(Modifier.matchParentSize())
        // Short landscape screens split the clue and the team; either column can scroll.
        if (m.mode == LayoutMode.TWO_PANE) {
            Row(Modifier.fillMaxSize().padding(m.cardPad.dp), horizontalArrangement = Arrangement.spacedBy(m.sectionGap.dp)) {
                BoxWithConstraints(Modifier.weight(0.40f).fillMaxHeight()) {
                    val pictureSize = minOf(maxWidth, maxHeight * 0.60f, 260.dp)
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        AdventureClue(round, imageRes, result, pictureSize)
                    }
                }
                Column(Modifier.weight(0.60f).fillMaxHeight().verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
                    AdventurePlayArea(round, selected, answer, result, choose) {
                        if (selected.isNotEmpty()) {
                            selected.removeAt(selected.lastIndex)
                            onSelection(round.selection(selected))
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(m.cardPad.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AdventureClue(round, imageRes, result, 220.dp)
                Spacer(Modifier.height(m.sectionGap.dp))
                AdventurePlayArea(round, selected, answer, result, choose) {
                    if (selected.isNotEmpty()) {
                        selected.removeAt(selected.lastIndex)
                        onSelection(round.selection(selected))
                    }
                }
            }
        }
    }
}

@Composable
private fun AdventureClue(round: SpellingAdventureRound, imageRes: Int?, result: Boolean?, pictureSize: Dp) {
    val m = LocalMetrics.current
    val ctx = LocalContext.current
    val generated by key(round.word, imageRes) {
        produceState<android.graphics.Bitmap?>(null) {
            if (imageRes == null) value = EducationalImages.load(ctx.applicationContext, round.word)
        }
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(m.itemGap.dp)) {
        Text("WORD QUEST", color = adventureInk, fontSize = m.stageTitle.sp, fontWeight = FontWeight.ExtraBold)
        val picture = Modifier.size(pictureSize).clip(RoundedCornerShape(m.corner.dp)).background(Color.White)
        if (imageRes != null) {
            Image(painterResource(imageRes), contentDescription = "Picture clue. Listen to hear the word.",
                modifier = picture)
        } else {
            generated?.let {
                Image(it.asImageBitmap(), contentDescription = "Picture clue",
                    modifier = picture)
            }
        }
        Text(round.prompt, color = adventureInk, fontSize = m.instruction.sp, lineHeight = m.lineHeight(m.instruction).sp,
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        FilledTonalButton(
            onClick = {
                SpellingAudio.stop()
                TtsManager.speak(ctx, if (result == null) round.speech else SpellingLetters.reviewSpeech(round.word),
                    english = true, requireLanguage = true)
            },
            modifier = Modifier.heightIn(min = m.minTouch.dp),
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFFFFD76A), contentColor = adventureInk)
        ) {
            Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null)
            Spacer(Modifier.width(m.itemGap.dp))
            Text("Listen", fontSize = m.buttonLabel.sp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdventurePlayArea(
    round: SpellingAdventureRound,
    selected: List<Int>,
    answer: String,
    result: Boolean?,
    onChoose: (Int, String) -> Unit,
    onUndo: () -> Unit
) {
    val m = LocalMetrics.current
    val slots = round.slots(selected)
    if (slots.isNotEmpty()) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(m.itemGap.dp / 2, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(m.itemGap.dp / 2)) {
            slots.forEach { letter ->
                Box(Modifier.size(m.minTouch.dp).clip(RoundedCornerShape((m.corner / 2).dp)).background(Color.White), contentAlignment = Alignment.Center) {
                    Text(letter, color = adventureInk, fontWeight = FontWeight.ExtraBold, fontSize = m.option.sp)
                }
            }
        }
        Spacer(Modifier.height(m.itemGap.dp))
    }
    if (round.building) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text("${selected.size} / ${round.word.length}", color = adventureInk, fontSize = m.statusLine.sp)
            Spacer(Modifier.width(m.itemGap.dp))
            OutlinedButton(onClick = onUndo, enabled = result == null && selected.isNotEmpty(),
                modifier = Modifier.heightIn(min = m.minTouch.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = adventureInk)) { Text("Undo", fontSize = m.buttonLabel.sp) }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth.value >= m.minTouch * 5) 4 else 2
        Column(verticalArrangement = Arrangement.spacedBy(m.itemGap.dp)) {
            round.choices.indices.chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(m.itemGap.dp)) {
                    row.forEach { index ->
                        val choice = round.choices[index]
                        val chosen = index in selected
                        val correctChoice = result != null && !round.building && choice == answer
                        SpellingTile(choice, chosen, correctChoice || (result == true && chosen),
                            enabled = result == null && (!round.building || (!chosen && selected.size < round.word.length)),
                            modifier = Modifier.weight(1f), onClick = { onChoose(index, choice) })
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
    Spacer(Modifier.height(m.itemGap.dp))
    Text(
        when (result) {
            true -> "Great job!  ${round.word}"
            false -> "Let's learn it: ${if (round.building) round.word else answer}"
            null -> when {
                selected.size == if (round.building) round.word.length else 1 -> "Tap Continue to check."
                round.building -> "Tap the letters in order."
                else -> "Tap an answer."
            }
        },
        modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        color = adventureInk, fontSize = m.feedback.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold
    )
    if (result == false) {
        Text(SpellingLetters.answer(round.word.toList()), color = adventureInk, fontSize = m.option.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SpellingTile(label: String, chosen: Boolean, celebrate: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val m = LocalMetrics.current
    Box(
        modifier.heightIn(min = (m.minTouch * 1.65f).dp).clip(RoundedCornerShape(m.corner.dp))
            .background(if (chosen || celebrate) Color(0xFFFFF1BB) else Color.White)
            .border(if (chosen || celebrate) 3.dp else 1.dp, if (celebrate) Color(0xFF297B48) else if (chosen) adventureInk else Color(0xFFD4E1CD), RoundedCornerShape(m.corner.dp))
            .selectable(selected = chosen, enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { if (celebrate) stateDescription = "Correct" }
            .padding((m.itemGap / 2).dp),
        contentAlignment = Alignment.Center
    ) {
        Text(if (celebrate) "✓ $label" else label, color = adventureInk,
            fontSize = (if (label.length == 1) m.option * 1.75f else m.option).sp,
            fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
    }
}
