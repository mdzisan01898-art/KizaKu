// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.manga

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.domain.model.MangaProgressInfo
import com.kestrel.domain.model.MangaSummary

/** Opens the reader directly at the saved chapter and page. Provided by the app shell. */
val LocalResumeManga = staticCompositionLocalOf<((MangaProgressInfo) -> Unit)?> { null }

@Composable
internal fun MangaContinueReadingRow(
    entries: List<MangaProgressInfo>,
    onOpenManga: (MangaSummary) -> Unit
) {
    val colors = rememberMangaThemeColors()
    val resume = LocalResumeManga.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Continue Reading", color = colors.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(entries, key = { it.mangaId }) { entry ->
                val request = rememberKestrelImageRequest(entry.coverUrl, emptyMap(), 240, 340)
                Column(
                    modifier = Modifier
                        .width(108.dp)
                        .clickable {
                            if (resume != null) {
                                resume(entry)
                            } else {
                                onOpenManga(
                                    MangaSummary(
                                        id = entry.mangaId,
                                        extensionId = entry.extensionId,
                                        sourceId = entry.sourceId,
                                        sourceName = entry.sourceName,
                                        title = entry.title,
                                        url = entry.url,
                                        coverUrl = entry.coverUrl
                                    )
                                )
                            }
                        },
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AsyncImage(
                        model = request,
                        contentDescription = entry.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.68f)
                            .clip(RoundedCornerShape(11.dp))
                            .background(colors.surfaceLow)
                    )
                    Text(
                        entry.title,
                        color = colors.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        entry.lastChapterName.orEmpty(),
                        color = colors.textSecondary,
                        fontSize = 10.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            }
        }
    }
}
