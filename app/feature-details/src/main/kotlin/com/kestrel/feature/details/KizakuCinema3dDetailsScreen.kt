// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.feature.details

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.kestrel.domain.model.Episode
import com.kestrel.domain.model.MediaCommentItem
import com.kestrel.domain.model.MediaDetails
import com.kestrel.domain.model.MediaSummary
import com.kestrel.domain.model.TmdbExtendedMediaDetails
import com.kestrel.domain.model.TrailerInfo
import com.kestrel.domain.model.WatchlistBucket

/** Detail Page Style 2: centred 3D title logo hero over the same boxed layout as Style 1. */
@Composable
fun KizakuCinema3dDetailsScreen(
    details: MediaDetails,
    extended: TmdbExtendedMediaDetails,
    isFavorite: Boolean,
    savedBucket: WatchlistBucket?,
    isNotified: Boolean,
    comments: List<MediaCommentItem>,
    verticalEpisodeList: Boolean,
    onBack: () -> Unit,
    onPlayEpisode: (Episode?) -> Unit,
    onDownload: (Episode?) -> Unit,
    onToggleFavorite: () -> Unit,
    onSelectListBucket: (WatchlistBucket) -> Unit,
    onToggleNotify: () -> Unit,
    onShare: () -> Unit,
    onOpenTrailer: (TrailerInfo) -> Unit,
    onPostComment: (String) -> Unit,
    onOpenRecommendation: (MediaSummary) -> Unit,
    modifier: Modifier = Modifier,
    lastEpisodeId: String? = null,
    onOpenCastPerson: (String) -> Unit = {}
) {
    KizakuBoxedDetails(
        cinemaHero = true,
        details = details,
        extended = extended,
        isFavorite = isFavorite,
        savedBucket = savedBucket,
        isNotified = isNotified,
        comments = comments,
        verticalEpisodeList = verticalEpisodeList,
        lastEpisodeId = lastEpisodeId,
        onBack = onBack,
        onPlayEpisode = onPlayEpisode,
        onDownload = onDownload,
        onToggleFavorite = onToggleFavorite,
        onSelectListBucket = onSelectListBucket,
        onToggleNotify = onToggleNotify,
        onShare = onShare,
        onOpenTrailer = onOpenTrailer,
        onPostComment = onPostComment,
        onOpenRecommendation = onOpenRecommendation,
        onOpenCastPerson = onOpenCastPerson,
        modifier = modifier
    )
}
