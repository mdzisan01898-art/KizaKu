// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.settings

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

internal object ModernSettingsPalette {
    val Background = Color(0xFF0E0F0E)
    val CardSurface = Color(0xFF1A1B1A)
    val SearchSurface = Color(0xFF232523)
    val Divider = Color(0xFF272927)
    val InkPrimary = Color(0xFFF2F2F0)
    val InkSecondary = Color(0xFF9EA29E)
    val Chevron = Color(0xFF727672)

    val Orange = Color(0xFFF59E0B)
    val Coral = Color(0xFFF97316)
    val Green = Color(0xFF22C55E)
    val Blue = Color(0xFF3B82F6)
    val Yellow = Color(0xFFEAB308)
    val Purple = Color(0xFFA855F7)
    val Teal = Color(0xFF14B8A6)
    val Pink = Color(0xFFEC4899)
    val Cyan = Color(0xFF06B6D4)
}

internal data class ModernSettingsSearchItem<T>(
    val key: String,
    val title: String,
    val breadcrumb: String,
    val keywords: String,
    val target: T
)

internal object ModernRecentSettingsStore {
    private const val PREFS = "kizaku_modern_settings_recent"
    private const val KEY_LIST = "recent_keys"
    private const val MAX_ITEMS = 8

    fun load(context: Context): List<String> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LIST, "")
            .orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split('|').map { it.trim() }.filter { it.isNotEmpty() }.take(MAX_ITEMS)
    }

    fun record(context: Context, key: String) {
        if (key.isBlank()) return
        val updated = (listOf(key) + load(context).filterNot { it == key }).take(MAX_ITEMS)
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LIST, updated.joinToString("|"))
            .apply()
    }
}

@Composable
internal fun ModernSettingsTopBar(
    onBack: () -> Unit,
    onSearch: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = "Back",
                tint = ModernSettingsPalette.InkPrimary,
                modifier = Modifier.size(30.dp)
            )
        }
        if (onSearch != null) {
            IconButton(onClick = onSearch, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Search settings",
                    tint = ModernSettingsPalette.InkPrimary,
                    modifier = Modifier.size(25.dp)
                )
            }
        }
    }
}

@Composable
internal fun ModernSettingsLargeTitle(
    title: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        color = ModernSettingsPalette.InkPrimary,
        fontSize = 33.sp,
        lineHeight = 38.sp,
        fontWeight = FontWeight.Normal,
        letterSpacing = (-0.6).sp,
        modifier = modifier.padding(horizontal = 4.dp)
    )
}

@Composable
internal fun ModernThemeBannerCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(90.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFF1A1C1B),
                        Color(0xFF212422),
                        Color(0xFF3A413E)
                    )
                )
            )
            .clickable(onClick = onClick)
    ) {
        // Subtle moon, stars & soft hills artwork on the right side
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            val backHill = Path().apply {
                moveTo(w * 0.56f, h)
                cubicTo(w * 0.66f, h * 0.72f, w * 0.72f, h * 0.66f, w * 0.80f, h * 0.76f)
                cubicTo(w * 0.88f, h * 0.86f, w * 0.94f, h * 0.56f, w, h * 0.60f)
                lineTo(w, h)
                close()
            }
            drawPath(path = backHill, color = Color.White.copy(alpha = 0.14f))

            val frontHill = Path().apply {
                moveTo(w * 0.68f, h)
                cubicTo(w * 0.76f, h * 0.80f, w * 0.83f, h * 0.78f, w * 0.91f, h * 0.84f)
                cubicTo(w * 0.95f, h * 0.87f, w * 0.98f, h * 0.76f, w, h * 0.74f)
                lineTo(w, h)
                close()
            }
            drawPath(path = frontHill, color = Color.White.copy(alpha = 0.22f))

            // Crescent moon
            val moonCenter = Offset(w * 0.82f, h * 0.44f)
            val moonRadius = h * 0.17f
            drawCircle(
                color = Color.White.copy(alpha = 0.14f),
                radius = moonRadius * 1.9f,
                center = moonCenter
            )
            drawCircle(
                color = Color(0xFFF6F7F4),
                radius = moonRadius,
                center = moonCenter
            )
            drawCircle(
                color = Color(0xFF333936),
                radius = moonRadius * 0.9f,
                center = Offset(moonCenter.x + moonRadius * 0.46f, moonCenter.y - moonRadius * 0.14f)
            )

            // Twinkling stars
            drawCircle(Color.White.copy(alpha = 0.85f), radius = 2.dp.toPx(), center = Offset(w * 0.76f, h * 0.24f))
            drawCircle(Color.White.copy(alpha = 0.75f), radius = 1.6.dp.toPx(), center = Offset(w * 0.89f, h * 0.30f))
            drawCircle(Color.White.copy(alpha = 0.60f), radius = 1.2.dp.toPx(), center = Offset(w * 0.73f, h * 0.56f))
            drawCircle(Color.White.copy(alpha = 0.70f), radius = 1.5.dp.toPx(), center = Offset(w * 0.87f, h * 0.54f))
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Palette,
                contentDescription = null,
                tint = ModernSettingsPalette.Orange,
                modifier = Modifier.size(25.dp)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Theme",
                    color = ModernSettingsPalette.InkPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Normal
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = ModernSettingsPalette.Chevron,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
internal fun ModernSettingsGroupCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(ModernSettingsPalette.CardSurface),
        content = content
    )
}

@Composable
internal fun ModernSettingsRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String? = null,
    showDivider: Boolean = false,
    onClick: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(24.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    color = ModernSettingsPalette.InkPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = ModernSettingsPalette.InkSecondary,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = ModernSettingsPalette.Chevron,
                modifier = Modifier.size(22.dp)
            )
        }
        if (showDivider) {
            HorizontalDivider(
                color = ModernSettingsPalette.Divider,
                thickness = 1.dp,
                modifier = Modifier.padding(start = 62.dp, end = 20.dp)
            )
        }
    }
}

@Composable
internal fun <T> ModernSettingsSearchScreen(
    items: List<ModernSettingsSearchItem<T>>,
    recentKeys: List<String>,
    onBack: () -> Unit,
    onSelect: (ModernSettingsSearchItem<T>) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    val displayed = remember(query, items, recentKeys) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) {
            val byKey = items.associateBy { it.key }
            recentKeys.mapNotNull { byKey[it] }.ifEmpty { items.take(6) }
        } else {
            items.filter { entry ->
                entry.title.lowercase(Locale.US).contains(q) ||
                    entry.breadcrumb.lowercase(Locale.US).contains(q) ||
                    entry.keywords.lowercase(Locale.US).contains(q)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ModernSettingsPalette.Background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Search pill header matching reference design
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = ModernSettingsPalette.InkPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(ModernSettingsPalette.SearchSurface)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search settings",
                            color = ModernSettingsPalette.InkSecondary,
                            fontSize = 16.sp
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = ModernSettingsPalette.InkPrimary,
                            fontSize = 16.sp
                        ),
                        cursorBrush = SolidColor(ModernSettingsPalette.InkPrimary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }
                if (query.isNotEmpty()) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Clear",
                        tint = ModernSettingsPalette.InkSecondary,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { query = "" }
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "search_section_label") {
                Text(
                    text = if (query.isBlank()) "Recently opened" else "Search results (${displayed.size})",
                    color = ModernSettingsPalette.InkSecondary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }

            if (displayed.isEmpty()) {
                item(key = "search_empty") {
                    ModernSettingsGroupCard {
                        Text(
                            text = "No settings found for \"$query\"",
                            color = ModernSettingsPalette.InkSecondary,
                            fontSize = 14.5.sp,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                item(key = "search_results_card") {
                    ModernSettingsGroupCard {
                        displayed.forEachIndexed { idx, entry ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(entry) }
                                    .padding(horizontal = 20.dp, vertical = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = entry.title,
                                        color = ModernSettingsPalette.InkPrimary,
                                        fontSize = 16.5.sp,
                                        fontWeight = FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = entry.breadcrumb,
                                        color = ModernSettingsPalette.InkSecondary,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = ModernSettingsPalette.Chevron,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            if (idx < displayed.lastIndex) {
                                HorizontalDivider(
                                    color = ModernSettingsPalette.Divider,
                                    thickness = 1.dp,
                                    modifier = Modifier.padding(horizontal = 20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
