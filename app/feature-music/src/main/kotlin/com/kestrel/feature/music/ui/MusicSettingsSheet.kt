// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.music.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.domain.repository.EchoMusicProviderInfo
import com.kestrel.feature.music.model.MusicAppearanceSettings
import com.kestrel.feature.music.model.MusicHomeStyle
import com.kestrel.feature.music.model.MusicPlayerStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicSettingsSheet(
    appearance: MusicAppearanceSettings,
    echoProviders: List<EchoMusicProviderInfo>,
    selectedEchoProviderId: String?,
    accent: Color,
    onSelectPlayerStyle: (MusicPlayerStyle) -> Unit,
    onSelectHomeStyle: (MusicHomeStyle) -> Unit,
    onSelectEchoProvider: (String?) -> Unit,
    onRefreshEchoProviders: () -> Unit,
    onOpenStudioEqualizer: (() -> Unit)? = null,
    onReturnToProfile: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var playerStyleExpanded by rememberSaveable { mutableStateOf(false) }
    var homeStyleExpanded by rememberSaveable { mutableStateOf(false) }
    var echoProviderExpanded by rememberSaveable { mutableStateOf(false) }

    val selectedEchoName = echoProviders.firstOrNull { it.id == selectedEchoProviderId }?.name
        ?: "YouTube Music (Default)"

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF101218),
        contentColor = Color.White,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(42.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f))
            )
        }
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Music Settings",
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Styles & Echo Music providers",
                            color = Color.White.copy(alpha = 0.62f),
                            fontSize = 12.5.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close Music Settings",
                            tint = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }

            // 1. Expandable Music Player Style Picker ([] / [] / √ / [] / [])
            item(key = "player_style_accordion") {
                ExpandableSettingsAccordion(
                    icon = Icons.Rounded.Album,
                    title = "Music Player Style",
                    activeLabel = appearance.playerStyle.displayName,
                    accent = accent,
                    expanded = playerStyleExpanded,
                    onToggle = { playerStyleExpanded = !playerStyleExpanded }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MusicPlayerStyle.entries.forEach { style ->
                            val selected = style == appearance.playerStyle
                            SelectableStyleOptionRow(
                                title = style.displayName,
                                subtitle = style.subtitle,
                                previewBg = Color(style.previewBgHex),
                                previewSurface = Color(style.previewSurfaceHex),
                                previewAccent = Color(style.previewAccentHex),
                                selected = selected,
                                accent = accent,
                                onClick = { onSelectPlayerStyle(style) }
                            )
                        }
                    }
                }
            }

            // 2. Expandable Music Home Style Picker ([] / [] / √ / [] / [])
            item(key = "home_style_accordion") {
                ExpandableSettingsAccordion(
                    icon = Icons.Rounded.Home,
                    title = "Music Home Style",
                    activeLabel = appearance.homeStyle.displayName,
                    accent = accent,
                    expanded = homeStyleExpanded,
                    onToggle = { homeStyleExpanded = !homeStyleExpanded }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MusicHomeStyle.entries.forEach { style ->
                            val selected = style == appearance.homeStyle
                            SelectableStyleOptionRow(
                                title = style.displayName,
                                subtitle = style.subtitle,
                                previewBg = Color(style.previewBgHex),
                                previewSurface = Color(style.previewSurfaceHex),
                                previewAccent = Color(style.previewAccentHex),
                                selected = selected,
                                accent = accent,
                                onClick = { onSelectHomeStyle(style) }
                            )
                        }
                    }
                }
            }

            // 3. Expandable Echo Music Provider Picker (Echo MUSIC providers ONLY)
            item(key = "echo_provider_accordion") {
                ExpandableSettingsAccordion(
                    icon = Icons.Rounded.Extension,
                    title = "Echo Music Provider",
                    activeLabel = selectedEchoName,
                    accent = accent,
                    expanded = echoProviderExpanded,
                    onToggle = { echoProviderExpanded = !echoProviderExpanded },
                    trailingAction = {
                        IconButton(
                            onClick = onRefreshEchoProviders,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh Echo Music providers",
                                tint = Color.White.copy(alpha = 0.8f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        EchoProviderOptionRow(
                            title = "YouTube Music (Default)",
                            subtitle = "Built-in KizaKu music catalog & lyrics",
                            iconUrl = null,
                            selected = selectedEchoProviderId == null,
                            accent = accent,
                            onClick = { onSelectEchoProvider(null) }
                        )

                        if (echoProviders.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.05f))
                                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                                    .padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "No Echo Music extensions installed",
                                    color = Color.White,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Install an Echo Music provider (Spotify, Deezer, JioSaavn, SoundCloud, etc.) from Settings → Extensions, enable it, then tap Refresh above. Only Echo Music providers appear here.",
                                    color = Color.White.copy(alpha = 0.62f),
                                    fontSize = 11.8.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        } else {
                            echoProviders.forEach { provider ->
                                EchoProviderOptionRow(
                                    title = provider.name,
                                    subtitle = provider.subtitle.ifBlank { "Echo Music Extension" },
                                    iconUrl = provider.iconUrl,
                                    selected = selectedEchoProviderId == provider.id,
                                    accent = accent,
                                    onClick = { onSelectEchoProvider(provider.id) }
                                )
                            }
                        }
                    }
                }
            }

            item(key = "quick_actions_divider") {
                HorizontalDivider(
                    color = Color.White.copy(alpha = 0.08f),
                    modifier = Modifier.padding(vertical = 2.dp)
                )
            }

            if (onOpenStudioEqualizer != null) {
                item(key = "studio_eq") {
                    QuickActionRow(
                        icon = Icons.Rounded.GraphicEq,
                        title = "Studio Equalizer",
                        subtitle = "5-band EQ, Bass Boost & Loudness",
                        accent = accent,
                        onClick = {
                            onDismiss()
                            onOpenStudioEqualizer()
                        }
                    )
                }
            }

            item(key = "return_profile") {
                QuickActionRow(
                    icon = Icons.Rounded.Person,
                    title = "Return to KizaKu",
                    subtitle = "Exit Music and go back to app home",
                    accent = accent,
                    onClick = {
                        onDismiss()
                        onReturnToProfile()
                    }
                )
            }
        }
    }
}

@Composable
private fun ExpandableSettingsAccordion(
    icon: ImageVector,
    title: String,
    activeLabel: String,
    accent: Color,
    expanded: Boolean,
    onToggle: () -> Unit,
    trailingAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "accordion_chevron"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF171A23))
            .border(
                width = 1.dp,
                color = if (expanded) accent.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.09f),
                shape = RoundedCornerShape(18.dp)
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = activeLabel,
                    color = accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            trailingAction?.invoke()
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = if (expanded) "Collapse" else "Expand",
                tint = Color.White.copy(alpha = 0.72f),
                modifier = Modifier
                    .size(24.dp)
                    .rotate(chevronRotation)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
            ) {
                content()
            }
        }
    }
}

@Composable
private fun SelectableStyleOptionRow(
    title: String,
    subtitle: String,
    previewBg: Color,
    previewSurface: Color,
    previewAccent: Color,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) accent.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.04f))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Mini style card swatch
        Box(
            modifier = Modifier
                .size(width = 38.dp, height = 46.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(previewBg)
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(9.dp))
                .padding(5.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.matchParentSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(18.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(previewSurface)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(previewAccent)
                )
                Row(
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(previewAccent)
                    )
                }
            }
        }

        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.58f),
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (selected) accent else Color.Transparent)
                .border(
                    width = 1.5.dp,
                    color = if (selected) accent else Color.White.copy(alpha = 0.25f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = Color.Black,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun EchoProviderOptionRow(
    title: String,
    subtitle: String,
    iconUrl: String?,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) accent.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.04f))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else Color.White.copy(alpha = 0.08f),
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!iconUrl.isNullOrBlank()) {
            AsyncImage(
                model = iconUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.LibraryMusic,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.58f),
                fontSize = 11.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(if (selected) accent else Color.Transparent)
                .border(
                    width = 1.5.dp,
                    color = if (selected) accent else Color.White.copy(alpha = 0.25f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = Color.Black,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun QuickActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF171A23))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(19.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = Color.White.copy(alpha = 0.56f),
                fontSize = 11.8.sp
            )
        }
    }
}
