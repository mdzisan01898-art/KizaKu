// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.player.upscale

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.MovieFilter
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import kotlin.math.roundToInt

enum class ColorShadersDrawerTab(val title: String, val icon: ImageVector) {
    SHADERS("Shaders", Icons.Outlined.Visibility),
    PRESETS("Presets", Icons.Outlined.GridView),
    CUSTOM("Custom", Icons.Outlined.Tune),
    VISUAL("Visual", Icons.Outlined.MovieFilter)
}

/**
 * Horizontal Bottom-Bar Anime4K + Ghibli Painterly Blur + Color Presets Overlay.
 * Matches `Screenshot_20261222_093807_6423e1ee.jpg`:
 *  - Floating top-right Compare pill toggle
 *  - Interactive full-height draggable cyan Vertical Split Divider (`Original` | `Anime4K / Ghibli`)
 *  - Bottom glass dock with `Shaders | Presets | Custom | Visual` tabs, `Intensity` slider,
 *    `Reset`, `ON/OFF` toggle, `X` Close, and horizontal strip of 16:9 live preview cards.
 */
@Composable
fun ColorAndShadersSheet(
    settings: VideoUpscaleSettings,
    previewArtworkUrl: String?,
    compareActive: Boolean,
    compareSplitFraction: Float = 0.5f,
    onUpdateSettings: (VideoUpscaleSettings) -> Unit,
    onToggleCompare: (Boolean) -> Unit,
    onUpdateCompareSplit: (Float) -> Unit = {},
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = KestrelTheme.colors
    var activeTab by remember { mutableStateOf(ColorShadersDrawerTab.SHADERS) }
    var activePickerKind by remember { mutableStateOf<String?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Live Draggable Vertical Split-Screen Before / After Divider (above bottom bar)
        if (compareActive) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 205.dp)
            ) {
                val widthPx = with(LocalDensity.current) { maxWidth.toPx().coerceAtLeast(1f) }
                val handleX = (compareSplitFraction.coerceIn(0.08f, 0.92f) * widthPx).roundToInt()

                // Left ("Original") & Right ("Anime4K / Ghibli") labels
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(start = 16.dp, top = 16.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("Before · Original", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(end = 16.dp, top = 56.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0E131D).copy(alpha = 0.78f))
                        .border(1.dp, Color(0xFF22D3EE).copy(alpha = 0.65f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    val afterLabel = if (settings.anime4kMode != Anime4KShaderMode.OFF) {
                        "After · ${settings.anime4kMode.displayName}"
                    } else if (settings.upscaleEnabled) {
                        "After · ${settings.qualityProfile.displayName}"
                    } else {
                        "After · Graded"
                    }
                    Text(afterLabel, color = Color(0xFF22D3EE), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }

                // Vertical Cyan Divider + Drag Handle
                Box(
                    modifier = Modifier
                        .offset { IntOffset(handleX - 18, 0) }
                        .width(36.dp)
                        .fillMaxHeight()
                        .pointerInput(widthPx) {
                            detectHorizontalDragGestures { change, dragAmount ->
                                change.consume()
                                val next = (compareSplitFraction + dragAmount / widthPx).coerceIn(0.08f, 0.92f)
                                onUpdateCompareSplit(next)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(Color(0xFF22D3EE))
                    )
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF0E131D).copy(alpha = 0.92f))
                            .border(2.dp, Color(0xFF22D3EE), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Code,
                            contentDescription = "Drag Compare",
                            tint = Color(0xFF22D3EE),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // 2. Floating Top-Right Compare Pill
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 14.dp, end = 16.dp)
                .clip(CircleShape)
                .background(colors.canvas.copy(alpha = 0.84f))
                .border(1.dp, if (compareActive) Color(0xFF22D3EE) else colors.borderStrong, CircleShape)
                .clickable { onToggleCompare(!compareActive) }
                .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "Compare",
                color = if (compareActive) Color(0xFF22D3EE) else colors.textPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
            Switch(
                checked = compareActive,
                onCheckedChange = onToggleCompare,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.Black,
                    checkedTrackColor = Color(0xFF22D3EE),
                    uncheckedThumbColor = colors.textSecondary,
                    uncheckedTrackColor = colors.surfaceHigh
                ),
                modifier = Modifier.height(26.dp)
            )
        }

        // 3. Horizontal Bottom Bar Panel (Shaders | Presets | Custom | Visual + Horizontal Cards)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(colors.canvas.copy(alpha = 0.90f))
                .border(1.dp, colors.borderStrong.copy(alpha = 0.72f), RoundedCornerShape(22.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Compact Top Control Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, tint = colors.accent, modifier = Modifier.size(16.dp))
                    Text("Anime4K", color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                }

                // Tabs
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ColorShadersDrawerTab.entries.forEach { tab ->
                        val selected = activeTab == tab
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (selected) colors.accent else colors.surfaceLow)
                                .border(1.dp, if (selected) colors.accent else colors.borderSubtle, CircleShape)
                                .clickable { activeTab = tab }
                                .padding(horizontal = 11.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.title,
                                tint = if (selected) colors.onAccent else colors.textSecondary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = tab.title,
                                color = if (selected) colors.onAccent else colors.textPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // Inline Intensity Slider + Deband toggle when on Shaders tab
                    if (activeTab == ColorShadersDrawerTab.SHADERS) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(colors.surfaceLow)
                                .border(1.dp, colors.borderSubtle, CircleShape)
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("Intensity ${settings.anime4kIntensityPercent}%", color = colors.accent, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                            Slider(
                                value = settings.anime4kIntensityPercent.toFloat(),
                                onValueChange = {
                                    onUpdateSettings(settings.copy(anime4kIntensityPercent = it.roundToInt().coerceIn(10, 100)))
                                },
                                valueRange = 10f..100f,
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.accent,
                                    activeTrackColor = colors.accent,
                                    inactiveTrackColor = colors.surfaceHigh
                                ),
                                modifier = Modifier.width(108.dp).height(24.dp)
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (settings.debandingEnabled) colors.accentDim else colors.surfaceLow)
                                .border(
                                    1.dp,
                                    if (settings.debandingEnabled) colors.accent else colors.borderSubtle,
                                    CircleShape
                                )
                                .clickable {
                                    onUpdateSettings(settings.copy(debandingEnabled = !settings.debandingEnabled))
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = if (settings.debandingEnabled) "Deband ON" else "Deband OFF",
                                color = if (settings.debandingEnabled) colors.accent else colors.textSecondary,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                // Reset + ON/OFF + Close
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceLow)
                        .border(1.dp, colors.borderSubtle, CircleShape)
                        .clickable(onClick = onReset),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Reset", tint = colors.textPrimary, modifier = Modifier.size(15.dp))
                }

                val isMasterOn = settings.upscaleEnabled || settings.anime4kMode != Anime4KShaderMode.OFF
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (isMasterOn) colors.accent else colors.surfaceLow)
                        .border(1.dp, if (isMasterOn) colors.accent else colors.borderSubtle, CircleShape)
                        .clickable {
                            if (isMasterOn) {
                                onUpdateSettings(settings.copy(upscaleEnabled = false, anime4kMode = Anime4KShaderMode.OFF))
                            } else {
                                onUpdateSettings(
                                    settings.copy(
                                        upscaleEnabled = true,
                                        anime4kMode = if (settings.anime4kMode == Anime4KShaderMode.OFF) Anime4KShaderMode.MODE_A else settings.anime4kMode
                                    )
                                )
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (isMasterOn) "ON" else "OFF",
                        color = if (isMasterOn) colors.onAccent else colors.textSecondary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }

                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceLow)
                        .border(1.dp, colors.borderSubtle, CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close", tint = colors.textPrimary, modifier = Modifier.size(15.dp))
                }
            }

            // Horizontal Card Strip Content `[] [] [] [] []`
            when (activeTab) {
                ColorShadersDrawerTab.SHADERS -> {
                    val orderedModes = listOf(
                        Anime4KShaderMode.OFF,
                        Anime4KShaderMode.MODE_A,
                        Anime4KShaderMode.MODE_B,
                        Anime4KShaderMode.MODE_C,
                        Anime4KShaderMode.MODE_AA,
                        Anime4KShaderMode.GHIBLI_STYLE,
                        Anime4KShaderMode.MODE_BB,
                        Anime4KShaderMode.MODE_CA
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(end = 4.dp)
                    ) {
                        items(orderedModes, key = { it.name }) { mode ->
                            val selected = settings.anime4kMode == mode
                            val previewMatrix = remember(mode) { shaderPreviewMatrix(mode) }
                            val isGhibli = mode == Anime4KShaderMode.GHIBLI_STYLE

                            Column(
                                modifier = Modifier
                                    .width(126.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) colors.accentDim else colors.surfaceLow)
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) colors.accent else colors.borderSubtle,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        onUpdateSettings(
                                            settings.copy(
                                                anime4kMode = mode,
                                                upscaleEnabled = mode != Anime4KShaderMode.OFF
                                            )
                                        )
                                    }
                                    .padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(colors.surfaceHigh)
                                ) {
                                    if (!previewArtworkUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = rememberKestrelImageRequest(previewArtworkUrl, emptyMap()),
                                            contentDescription = mode.displayName,
                                            contentScale = ContentScale.Crop,
                                            colorFilter = ColorFilter.colorMatrix(previewMatrix),
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .then(if (isGhibli) Modifier.blur(2.dp) else Modifier)
                                        )
                                    }
                                    if (isGhibli) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(4.dp)
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(colors.accent.copy(alpha = 0.88f))
                                                .padding(horizontal = 5.dp, vertical = 1.dp)
                                        ) {
                                            Text("Soft Blur", color = colors.onAccent, fontSize = 8.5.sp, fontWeight = FontWeight.ExtraBold)
                                        }
                                    }
                                    if (selected) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(colors.accent),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Outlined.Check, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(11.dp))
                                        }
                                    }
                                }
                                Text(
                                    text = mode.displayName,
                                    color = if (selected) colors.accent else colors.textPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = mode.subtitle,
                                    color = colors.textSecondary,
                                    fontSize = 9.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                ColorShadersDrawerTab.PRESETS -> {
                    val presets = PictureTonePreset.entries.filter { it != PictureTonePreset.CUSTOM }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(end = 4.dp)
                    ) {
                        items(presets, key = { it.name }) { preset ->
                            val selected = settings.picturePreset == preset
                            val previewMatrix = remember(preset) { previewColorMatrixFor(preset) }
                            Column(
                                modifier = Modifier
                                    .width(120.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) colors.accentDim else colors.surfaceLow)
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) colors.accent else colors.borderSubtle,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable { onUpdateSettings(settings.applyPicturePreset(preset)) }
                                    .padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(16f / 9f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(colors.surfaceHigh)
                                ) {
                                    if (!previewArtworkUrl.isNullOrBlank()) {
                                        AsyncImage(
                                            model = rememberKestrelImageRequest(previewArtworkUrl, emptyMap()),
                                            contentDescription = preset.displayName,
                                            contentScale = ContentScale.Crop,
                                            colorFilter = ColorFilter.colorMatrix(previewMatrix),
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    if (selected) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(colors.accent),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Outlined.Check, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(11.dp))
                                        }
                                    }
                                }
                                Text(
                                    text = preset.displayName,
                                    color = if (selected) colors.accent else colors.textPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                ColorShadersDrawerTab.CUSTOM -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HorizontalGradeSliderCard("Contrast", settings.contrast, 0.50f..2.00f, "${(settings.contrast * 100).roundToInt()}%") {
                            onUpdateSettings(settings.copy(picturePreset = PictureTonePreset.CUSTOM, contrast = VideoUpscaleSettings.round2(it)))
                        }
                        HorizontalGradeSliderCard("Brightness", settings.brightness.toFloat(), -50f..50f, "${settings.brightness}") {
                            onUpdateSettings(settings.copy(picturePreset = PictureTonePreset.CUSTOM, brightness = it.roundToInt()))
                        }
                        HorizontalGradeSliderCard("Saturation", settings.saturation, 0.00f..2.00f, "${(settings.saturation * 100).roundToInt()}%") {
                            onUpdateSettings(settings.copy(picturePreset = PictureTonePreset.CUSTOM, saturation = VideoUpscaleSettings.round2(it)))
                        }
                        HorizontalGradeSliderCard("Gamma", settings.gamma, 0.50f..2.00f, "${(settings.gamma * 100).roundToInt()}%") {
                            onUpdateSettings(settings.copy(picturePreset = PictureTonePreset.CUSTOM, gamma = VideoUpscaleSettings.round2(it)))
                        }
                        HorizontalGradeSliderCard("Depth", settings.depthPercent.toFloat(), 0f..100f, "${settings.depthPercent}%") {
                            onUpdateSettings(settings.copy(picturePreset = PictureTonePreset.CUSTOM, depthPercent = it.roundToInt()))
                        }
                        HorizontalGradeSliderCard("Hue", settings.hueDegrees.toFloat(), -180f..180f, "${settings.hueDegrees}°") {
                            onUpdateSettings(settings.copy(picturePreset = PictureTonePreset.CUSTOM, hueDegrees = it.roundToInt()))
                        }
                    }
                }

                ColorShadersDrawerTab.VISUAL -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StylizeLookPreset.entries.forEach { look ->
                            val selected = settings.stylizeLook == look
                            Column(
                                modifier = Modifier
                                    .width(108.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) colors.accentDim else colors.surfaceLow)
                                    .border(1.dp, if (selected) colors.accent else colors.borderSubtle, RoundedCornerShape(14.dp))
                                    .clickable { onUpdateSettings(settings.copy(upscaleEnabled = true, stylizeLook = look)) }
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(look.displayName, color = if (selected) colors.accent else colors.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text(look.description, color = colors.textSecondary, fontSize = 9.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        VisualChip("Luma: ${settings.lumaScaler.keyName}") { activePickerKind = "luma" }
                        VisualChip("Chroma: ${settings.chromaScaler.keyName}") { activePickerKind = "chroma" }
                        VisualChip("Downscale: ${settings.downscaler.keyName}") { activePickerKind = "down" }
                        VisualChip("Tone: ${settings.toneMapping.keyName}") { activePickerKind = "tone" }
                    }
                }
            }
        }
    }

    // Algorithm Picker Modal
    activePickerKind?.let { kind ->
        val options: List<Pair<String, () -> Unit>> = when (kind) {
            "luma" -> ScalerAlgorithmOption.entries.map { opt -> opt.keyName to { onUpdateSettings(settings.copy(lumaScaler = opt)) } }
            "chroma" -> ScalerAlgorithmOption.entries.map { opt -> opt.keyName to { onUpdateSettings(settings.copy(chromaScaler = opt)) } }
            "down" -> ScalerAlgorithmOption.entries.map { opt -> opt.keyName to { onUpdateSettings(settings.copy(downscaler = opt)) } }
            "dither" -> DitherDepthOption.entries.map { opt -> opt.keyName to { onUpdateSettings(settings.copy(ditherDepth = opt)) } }
            else -> ToneMappingOption.entries.map { opt -> opt.keyName to { onUpdateSettings(settings.copy(toneMapping = opt)) } }
        }
        val currentValue = when (kind) {
            "luma" -> settings.lumaScaler.keyName
            "chroma" -> settings.chromaScaler.keyName
            "down" -> settings.downscaler.keyName
            "dither" -> settings.ditherDepth.keyName
            else -> settings.toneMapping.keyName
        }

        AlertDialog(
            onDismissRequest = { activePickerKind = null },
            containerColor = colors.surfaceLow,
            title = {
                Text(
                    text = when (kind) {
                        "luma" -> "Scaling Algorithm (Luma)"
                        "chroma" -> "Chroma Scaler"
                        "down" -> "Downscaling Algorithm"
                        "dither" -> "Dither Depth"
                        else -> "Tone Mapping"
                    },
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    options.forEach { (label, apply) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    apply()
                                    activePickerKind = null
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(label, color = colors.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            RadioButton(
                                selected = currentValue == label,
                                onClick = {
                                    apply()
                                    activePickerKind = null
                                },
                                colors = RadioButtonDefaults.colors(selectedColor = colors.accent)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { activePickerKind = null }) {
                    Text("Close", color = colors.accent, fontWeight = FontWeight.Bold)
                }
            }
        )
    }
}

@Composable
private fun HorizontalGradeSliderCard(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    displayValue: String,
    onChange: (Float) -> Unit
) {
    val colors = KestrelTheme.colors
    Column(
        modifier = Modifier
            .width(156.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(colors.surfaceLow)
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = colors.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
            Text(displayValue, color = colors.accent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = valueRange,
            colors = SliderDefaults.colors(
                thumbColor = colors.accent,
                activeTrackColor = colors.accent,
                inactiveTrackColor = colors.surfaceHigh
            ),
            modifier = Modifier.height(28.dp)
        )
    }
}

@Composable
private fun VisualChip(label: String, onClick: () -> Unit) {
    val colors = KestrelTheme.colors
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(colors.surfaceLow)
            .border(1.dp, colors.borderSubtle, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(label, color = colors.textPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
    }
}

private fun shaderPreviewMatrix(mode: Anime4KShaderMode): ColorMatrix {
    val m = ColorMatrix()
    when (mode) {
        Anime4KShaderMode.OFF -> Unit
        Anime4KShaderMode.MODE_A -> m.setToSaturation(1.18f)
        Anime4KShaderMode.MODE_B -> m.setToSaturation(1.08f)
        Anime4KShaderMode.MODE_C -> m.setToSaturation(1.02f)
        Anime4KShaderMode.MODE_AA -> m.setToSaturation(1.25f)
        Anime4KShaderMode.GHIBLI_STYLE -> m.setToSaturation(1.28f)
        Anime4KShaderMode.MODE_BB -> m.setToSaturation(1.15f)
        Anime4KShaderMode.MODE_CA -> m.setToSaturation(1.10f)
    }
    return m
}

private fun previewColorMatrixFor(preset: PictureTonePreset): ColorMatrix {
    val m = ColorMatrix()
    m.setToSaturation(preset.saturation)
    val c = preset.contrast
    val b = preset.brightness * 1.4f
    val cm = ColorMatrix(
        floatArrayOf(
            c * preset.redGain, 0f, 0f, 0f, b + (1f - c) * 128f,
            0f, c * preset.greenGain, 0f, 0f, b + (1f - c) * 128f,
            0f, 0f, c * preset.blueGain, 0f, b + (1f - c) * 128f,
            0f, 0f, 0f, 1f, 0f
        )
    )
    m.timesAssign(cm)
    return m
}
