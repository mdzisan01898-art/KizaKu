// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kestrel.core.designsystem.AnisuFrostedCard
import com.kestrel.core.designsystem.AnisuFrostedTopBar
import com.kestrel.core.designsystem.AtelierPageStageBackdrop
import com.kestrel.core.designsystem.AuraToggleSwitch
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.kestrelNavClearance
import com.kestrel.core.preferences.AppUiStylePrefsStore
import com.kestrel.core.preferences.KestrelAtelierStore
import com.kestrel.core.preferences.KizakuDetailPageStyle
import com.kestrel.core.preferences.KizakuDownloadSheetStyle
import com.kestrel.core.preferences.KizakuLandscapePlayerStyle
import com.kestrel.core.preferences.KizakuPortraitPlayerStyle
import com.kestrel.core.preferences.KizakuSubtitleSwatches
import com.kestrel.core.preferences.SubtitlePrefsStore
import com.kestrel.core.preferences.SubtitleVisualEffect
import com.kestrel.domain.model.AnisuUiRedesignSettings
import com.kestrel.domain.model.FrostedBlurSettings

/**
 * Settings -> Appearance -> App UI Style folder screen.
 * Styled natively with KizaKu's AtelierPageStageBackdrop, AnisuFrostedTopBar, AnisuFrostedCard,
 * hairline dividers, white active segmented pills, and AuraToggleSwitch so it matches
 * "Chroma & Sky Studio" and "Theme & Effects" 1:1 across Light/Dark/Purple/Black/Custom themes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppUiStyleFolderPage(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        AppUiStylePrefsStore.initialize(context)
    }

    val colors = KestrelTheme.colors
    val navClearance = kestrelNavClearance()
    val atelier by KestrelAtelierStore.state.collectAsStateWithLifecycle()
    val uiStyle by AppUiStylePrefsStore.state.collectAsStateWithLifecycle()
    val subPrefs by SubtitlePrefsStore.state.collectAsStateWithLifecycle()
    val blurSettings = FrostedBlurSettings.PixelOsDefault

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
    ) {
        if (atelier.chroma.stageEnabled) {
            AtelierPageStageBackdrop(
                settings = AnisuUiRedesignSettings(amoledBlack = false),
                dynamicTintColor = colors.accent
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            AnisuFrostedTopBar(
                title = "App UI Style",
                onBack = onBack,
                blurSettings = blurSettings
            )

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = navClearance + 28.dp
                ),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // 1. Detail Page UI Styles (TMDB Powered)
                item(key = "detail_page_style_section") {
                    FrostedSettingsGroup(
                        header = "DETAIL PAGE UI STYLE",
                        blurSettings = blurSettings
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            KizakuDetailPageStyle.entries.forEach { option ->
                                val selected = uiStyle.detailPageStyle == option
                                NativeStyleOptionRow(
                                    title = option.displayName,
                                    subtitle = option.subtitle,
                                    selected = selected,
                                    onClick = {
                                        AppUiStylePrefsStore.update(uiStyle.copy(detailPageStyle = option))
                                    }
                                )
                            }

                            HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.45f))

                            NativeStyleSwitchRow(
                                title = "Vertical Episode List",
                                subtitle = "Show postered episode rows with runtime, rating & overview",
                                checked = uiStyle.verticalEpisodeList,
                                onCheckedChange = { checked ->
                                    AppUiStylePrefsStore.update(uiStyle.copy(verticalEpisodeList = checked))
                                }
                            )
                        }
                    }
                }

                // 2. Player UI Styles (Landscape & Portrait)
                item(key = "player_style_section") {
                    FrostedSettingsGroup(
                        header = "PLAYER UI STYLES",
                        blurSettings = blurSettings
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Landscape Player Layout",
                                color = colors.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            KizakuLandscapePlayerStyle.entries.forEach { option ->
                                val selected = uiStyle.landscapePlayerStyle == option
                                NativeStyleOptionRow(
                                    title = option.displayName,
                                    subtitle = option.subtitle,
                                    selected = selected,
                                    onClick = {
                                        AppUiStylePrefsStore.update(uiStyle.copy(landscapePlayerStyle = option))
                                    }
                                )
                            }

                            HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.45f))

                            Text(
                                text = "Portrait Player Layout",
                                color = colors.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            KizakuPortraitPlayerStyle.entries.forEach { option ->
                                val selected = uiStyle.portraitPlayerStyle == option
                                NativeStyleOptionRow(
                                    title = option.displayName,
                                    subtitle = option.subtitle,
                                    selected = selected,
                                    onClick = {
                                        AppUiStylePrefsStore.update(uiStyle.copy(portraitPlayerStyle = option))
                                    }
                                )
                            }

                            HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.45f))

                            NativeStyleSwitchRow(
                                title = "Separate Audio & Subtitle Menus",
                                subtitle = "Open dedicated Audio, Subtitles, Episodes & Server sheets",
                                checked = uiStyle.separateAudioAndSubtitleMenus,
                                onCheckedChange = { checked ->
                                    AppUiStylePrefsStore.update(uiStyle.copy(separateAudioAndSubtitleMenus = checked))
                                }
                            )
                        }
                    }
                }

                // 3. Download Flow & Anime4K Upscaler Defaults
                item(key = "download_and_upscaler_section") {
                    FrostedSettingsGroup(
                        header = "DOWNLOAD FLOW & ANIME4K",
                        blurSettings = blurSettings
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            KizakuDownloadSheetStyle.entries.forEach { option ->
                                val selected = uiStyle.downloadSheetStyle == option
                                NativeStyleOptionRow(
                                    title = option.displayName,
                                    subtitle = option.subtitle,
                                    selected = selected,
                                    onClick = {
                                        AppUiStylePrefsStore.update(uiStyle.copy(downloadSheetStyle = option))
                                    }
                                )
                            }

                            HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.45f))

                            NativeStyleSwitchRow(
                                title = "Anime4K Upscaler & Ghibli Shader",
                                subtitle = "Keep Mode A/B/C/A+A & Ghibli painterly GPU shaders ready on launch",
                                checked = uiStyle.anime4kDefaultEnabled,
                                onCheckedChange = { checked ->
                                    AppUiStylePrefsStore.update(uiStyle.copy(anime4kDefaultEnabled = checked))
                                }
                            )
                        }
                    }
                }

                // 4. Subtitle 24+ Colors & Visual Effects
                item(key = "subtitle_studio_style_section") {
                    FrostedSettingsGroup(
                        header = "SUBTITLE 24+ COLORS & EFFECTS",
                        blurSettings = blurSettings
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Live Preview Strip
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF0A0C12))
                                    .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                                    .padding(vertical = 15.dp, horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                val textColor = Color(subPrefs.textColorHex)
                                val bgModifier = when (subPrefs.effect) {
                                    SubtitleVisualEffect.FROSTED_BOX -> Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(subPrefs.backgroundColorHex).copy(alpha = subPrefs.backgroundOpacity.coerceIn(0.15f, 0.9f)))
                                        .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 12.dp, vertical = 5.dp)
                                    SubtitleVisualEffect.CINEMA_PILL -> Modifier
                                        .clip(CircleShape)
                                        .background(Color.Black.copy(alpha = 0.85f))
                                        .padding(horizontal = 14.dp, vertical = 5.dp)
                                    else -> Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                }
                                val shadowStyle = when (subPrefs.effect) {
                                    SubtitleVisualEffect.OUTLINE -> Shadow(Color.Black, blurRadius = 4f)
                                    SubtitleVisualEffect.DROP_SHADOW -> Shadow(Color.Black.copy(alpha = 0.95f), blurRadius = 10f)
                                    SubtitleVisualEffect.NEON_GLOW -> Shadow(colors.accent.copy(alpha = 0.95f), blurRadius = 14f)
                                    else -> null
                                }
                                Box(modifier = bgModifier) {
                                    Text(
                                        text = "KizaKu Anime4K • 24-Color Subtitles",
                                        style = TextStyle(
                                            color = textColor,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            shadow = shadowStyle
                                        )
                                    )
                                }
                            }

                            Text(
                                text = "Text Swatches (24 Colors)",
                                color = colors.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                KizakuSubtitleSwatches.textSwatches24.forEach { swatch ->
                                    val active = subPrefs.textColorHex == swatch.hex
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(Color(swatch.hex))
                                            .border(
                                                width = if (active) 2.5.dp else 1.dp,
                                                color = if (active) colors.accent else colors.borderStrong,
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                SubtitlePrefsStore.update(subPrefs.copy(textColorHex = swatch.hex))
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (active) {
                                            Icon(
                                                imageVector = Icons.Outlined.Check,
                                                contentDescription = swatch.name,
                                                tint = Color.Black,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = colors.borderSubtle.copy(alpha = 0.45f))

                            Text(
                                text = "Subtitle Visual Effect",
                                color = colors.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SubtitleVisualEffect.entries.forEach { fx ->
                                    val selected = subPrefs.effect == fx
                                    val pillBg = when {
                                        selected && !colors.isLightTheme -> Color.White
                                        selected -> colors.accent
                                        else -> Color.White.copy(alpha = if (colors.isLightTheme) 0.55f else 0.08f)
                                    }
                                    val pillFg = when {
                                        selected && !colors.isLightTheme -> Color(0xFF0E1015)
                                        selected -> colors.onAccent
                                        else -> colors.textPrimary
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(pillBg)
                                            .border(
                                                width = 1.dp,
                                                color = if (selected) pillBg else colors.borderSubtle.copy(alpha = 0.45f),
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable {
                                                SubtitlePrefsStore.update(subPrefs.copy(effect = fx))
                                            }
                                            .padding(horizontal = 12.dp, vertical = 7.dp)
                                    ) {
                                        Text(
                                            text = fx.displayName,
                                            color = pillFg,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FrostedSettingsGroup(
    header: String,
    blurSettings: FrostedBlurSettings,
    content: @Composable () -> Unit
) {
    val colors = KestrelTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = header,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp,
            color = colors.textSecondary,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        AnisuFrostedCard(
            blurSettings = blurSettings,
            modifier = Modifier.fillMaxWidth()
        ) {
            content()
        }
    }
}

@Composable
private fun NativeStyleOptionRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = KestrelTheme.colors
    val rowBg = if (selected) {
        if (colors.isLightTheme) colors.accentDim else Color.White.copy(alpha = 0.14f)
    } else {
        if (colors.isLightTheme) colors.surface.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.05f)
    }
    val rowBorder = if (selected) {
        if (colors.isLightTheme) colors.accent else Color.White.copy(alpha = 0.42f)
    } else {
        colors.borderSubtle.copy(alpha = 0.45f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(rowBg)
            .border(width = 1.dp, color = rowBorder, shape = RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                color = colors.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                color = colors.textSecondary,
                fontSize = 11.5.sp,
                lineHeight = 15.5.sp
            )
        }
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(
                    when {
                        selected && !colors.isLightTheme -> Color.White
                        selected -> colors.accent
                        else -> Color.Transparent
                    }
                )
                .border(
                    1.dp,
                    when {
                        selected && !colors.isLightTheme -> Color.White
                        selected -> colors.accent
                        else -> colors.borderStrong
                    },
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = "Selected",
                    tint = if (colors.isLightTheme) colors.onAccent else Color(0xFF0E1015),
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun NativeStyleSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 2.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                color = colors.textPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                color = colors.textSecondary,
                fontSize = 11.5.sp,
                lineHeight = 15.5.sp
            )
        }
        AuraToggleSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            accent = if (colors.isLightTheme) colors.accent else Color.White
        )
    }
}
