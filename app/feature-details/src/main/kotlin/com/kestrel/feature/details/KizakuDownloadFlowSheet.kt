// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.details

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.StreamSource

enum class KizakuDownloadScope(val title: String) {
    THIS_EPISODE("This episode only"),
    ALL_EPISODES("All episodes"),
    EPISODE_RANGE("Episode range"),
    NEXT_FIVE("Next 5 episodes")
}

/**
 * Redesigned KizaKu 2-Step Offline & Permanent Download Flow with Quality & Server Selection.
 * Styled natively with KestrelTheme.colors (Black / White / Purple / Accent) rather than
 * copying reference purple/lavender colors.
 */
@Composable
fun KizakuDownloadFlowSheet(
    title: String,
    targetEpisode: Episode?,
    allEpisodes: List<Episode>,
    streams: List<StreamSource>,
    isResolving: Boolean,
    errorMessage: String?,
    onRefreshSources: () -> Unit,
    onDismiss: () -> Unit,
    onStartDownloads: (
        episodesToQueue: List<Episode>,
        source: StreamSource?,
        qualityLabel: String,
        subtitleLang: String,
        permanentStorage: Boolean,
        autoDeleteDays: String
    ) -> Unit
) {
    val colors = KestrelTheme.colors
    var step by remember { mutableIntStateOf(1) }
    var scope by remember { mutableStateOf(KizakuDownloadScope.THIS_EPISODE) }

    val totalEps = allEpisodes.size.coerceAtLeast(1)
    var rangeStart by remember(totalEps) { mutableIntStateOf(1) }
    var rangeEnd by remember(totalEps) { mutableIntStateOf(totalEps) }

    var permanentStorage by remember { mutableStateOf(false) }
    var autoDeleteTimer by remember { mutableStateOf("Never") }
    var selectedQuality by remember { mutableStateOf("Best") }
    var selectedSourceId by remember(streams) { mutableStateOf(streams.firstOrNull()?.id ?: "") }
    var selectedSubLang by remember { mutableStateOf("English") }
    var showTips by remember { mutableStateOf(false) }
    var dontAskAgain by remember { mutableStateOf(false) }

    val chosenSource = streams.firstOrNull { it.id == selectedSourceId } ?: streams.firstOrNull()
    val effectiveEpisode = targetEpisode ?: allEpisodes.firstOrNull()

    fun resolveEpisodeBatch(): List<Episode> {
        if (allEpisodes.isEmpty()) return listOfNotNull(effectiveEpisode)
        return when (scope) {
            KizakuDownloadScope.THIS_EPISODE -> listOfNotNull(effectiveEpisode ?: allEpisodes.firstOrNull())
            KizakuDownloadScope.ALL_EPISODES -> allEpisodes
            KizakuDownloadScope.EPISODE_RANGE -> allEpisodes.filter {
                val n = it.episodeNumber ?: 1
                n in minOf(rangeStart, rangeEnd)..maxOf(rangeStart, rangeEnd)
            }.ifEmpty { listOfNotNull(effectiveEpisode) }
            KizakuDownloadScope.NEXT_FIVE -> {
                val startIdx = allEpisodes.indexOfFirst { it.id == effectiveEpisode?.id }.coerceAtLeast(0)
                allEpisodes.drop(startIdx).take(5)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (step == 1) "Download Manager" else "Quality, Server & Storage",
                    color = colors.textPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Folder,
                        contentDescription = null,
                        tint = colors.accent,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = title,
                        color = colors.textSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colors.surface)
                    .clickable(onClick = onDismiss),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Close",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }

        if (step == 1) {
            // STEP 1: Scope Picker
            val currentEpNum = effectiveEpisode?.episodeNumber ?: 1
            val currentEpName = effectiveEpisode?.name ?: "Episode $currentEpNum"
            listOf(
                KizakuDownloadScope.THIS_EPISODE to "E$currentEpNum • $currentEpName",
                KizakuDownloadScope.ALL_EPISODES to "$totalEps of $totalEps episodes ready",
                KizakuDownloadScope.EPISODE_RANGE to "Pick from & to (E1–E$totalEps)",
                KizakuDownloadScope.NEXT_FIVE to "Queue next 5 episodes automatically"
            ).forEach { (option, subtitle) ->
                val selected = scope == option
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (selected) colors.accentDim else colors.surface)
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) colors.accent else colors.borderSubtle,
                            shape = RoundedCornerShape(18.dp)
                        )
                        .clickable {
                            scope = option
                            if (option != KizakuDownloadScope.EPISODE_RANGE) {
                                step = 2
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (selected) colors.accent else colors.surfaceHigh),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Download,
                            contentDescription = null,
                            tint = if (selected) colors.onAccent else colors.accent,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(option.title, color = colors.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                        Text(subtitle, color = colors.textSecondary, fontSize = 12.sp)
                    }
                }
            }

            if (scope == KizakuDownloadScope.EPISODE_RANGE) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("From E$rangeStart", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surfaceHigh)
                            .clickable { rangeStart = if (rangeStart <= 1) totalEps else rangeStart - 1 }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                    Text("to", color = colors.textSecondary, fontSize = 12.sp)
                    Text("E$rangeEnd", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(colors.surfaceHigh)
                            .clickable { rangeEnd = if (rangeEnd >= totalEps) 1 else rangeEnd + 1 }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.accent)
                            .clickable { step = 2 }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text("Next →", color = colors.onAccent, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }

            Text(
                text = "Next you'll choose quality, stream server, and Offline (auto-delete) vs Permanent storage.",
                color = colors.textMuted,
                fontSize = 11.5.sp,
                lineHeight = 16.sp
            )
        } else {
            // STEP 2: Quality, Server Selection, Storage Mode & Subtitles
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(colors.surface)
                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Batch: ${scope.title} (${resolveEpisodeBatch().size} ep)",
                    color = colors.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Change",
                    color = colors.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { step = 1 }
                )
            }

            // Storage Mode Cards
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                listOf(false to "Offline Copy", true to "Permanent").forEach { (isPerm, label) ->
                    val selected = permanentStorage == isPerm
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) colors.accentDim else colors.surface)
                            .border(1.dp, if (selected) colors.accent else colors.borderSubtle, RoundedCornerShape(16.dp))
                            .clickable { permanentStorage = isPerm }
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(label, color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (isPerm) "Keep forever" else "App cache + auto-clean",
                            color = colors.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            if (!permanentStorage) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("Never", "7 days", "30 days", "After watched").forEach { timer ->
                        val active = autoDeleteTimer == timer
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (active) colors.accent else colors.surface)
                                .border(1.dp, if (active) colors.accent else colors.borderSubtle, CircleShape)
                                .clickable { autoDeleteTimer = timer }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "Auto-delete: $timer",
                                color = if (active) colors.onAccent else colors.textSecondary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Quality Selector
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Outlined.HighQuality, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                Text("Download Quality", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Best", "1080p", "720p", "480p", "360p").forEach { q ->
                    val active = selectedQuality == q
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) colors.accent else colors.surface)
                            .border(1.dp, if (active) colors.accent else colors.borderSubtle, RoundedCornerShape(12.dp))
                            .clickable { selectedQuality = q }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = q,
                            color = if (active) colors.onAccent else colors.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Server Selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Outlined.Dns, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                    Text("Server Selection (${streams.size})", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Text(
                    text = if (isResolving) "Scanning..." else "Refresh",
                    color = colors.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(enabled = !isResolving, onClick = onRefreshSources)
                )
            }

            if (isResolving && streams.isEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = colors.accent, strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.size(10.dp))
                    Text("Resolving download mirrors...", color = colors.textSecondary, fontSize = 12.5.sp)
                }
            } else if (!errorMessage.isNullOrBlank() && streams.isEmpty()) {
                Text(errorMessage, color = colors.statusError, fontSize = 12.sp)
            } else {
                streams.take(6).forEach { src ->
                    val selected = chosenSource?.id == src.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) colors.accentDim else colors.surface)
                            .border(1.dp, if (selected) colors.accent else colors.borderSubtle, RoundedCornerShape(14.dp))
                            .clickable { selectedSourceId = src.id }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${src.providerName} • ${src.extractorName}",
                                color = colors.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = listOfNotNull(
                                    src.qualityLabel,
                                    src.format.name,
                                    src.fileSizeLabel,
                                    src.languageTag
                                ).joinToString(" • "),
                                color = colors.textSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (selected) {
                            Icon(Icons.Outlined.Check, contentDescription = "Selected", tint = colors.accent, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            // Subtitle Track Inclusion
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Outlined.Subtitles, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                Text("Subtitles", color = colors.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("English", "Bengali", "Japanese", "None").forEach { sub ->
                    val active = selectedSubLang == sub
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (active) colors.accent else colors.surface)
                            .border(1.dp, if (active) colors.accent else colors.borderSubtle, CircleShape)
                            .clickable { selectedSubLang = sub }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(sub, color = if (active) colors.onAccent else colors.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // Expandable Tips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showTips = !showTips }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Download transfer tips", color = colors.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Icon(
                    imageVector = if (showTips) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            AnimatedVisibility(visible = showTips) {
                Text(
                    text = "One episode per provider downloads concurrently to prevent server rate-limiting and broken streams.",
                    color = colors.textMuted,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable { dontAskAgain = !dontAskAgain }
            ) {
                Checkbox(
                    checked = dontAskAgain,
                    onCheckedChange = { dontAskAgain = it },
                    colors = CheckboxDefaults.colors(checkedColor = colors.accent)
                )
                Text("Don't ask again for this title", color = colors.textSecondary, fontSize = 12.5.sp)
            }

            // Primary Queue CTA
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(CircleShape)
                    .background(colors.accent)
                    .clickable {
                        onStartDownloads(
                            resolveEpisodeBatch(),
                            chosenSource,
                            selectedQuality,
                            selectedSubLang,
                            permanentStorage,
                            autoDeleteTimer
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Start Download (${resolveEpisodeBatch().size} ep • $selectedQuality)",
                    color = colors.onAccent,
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}
