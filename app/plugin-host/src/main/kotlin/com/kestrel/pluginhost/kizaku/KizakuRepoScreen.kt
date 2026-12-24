// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.kizaku

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.AnisuFrostedCard
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.domain.model.FrostedBlurSettings

@Composable
fun KizakuRepoScreen(
    repo: ZakuRepoManifest,
    plugins: List<ZakuPluginRecord>,
    onInstallClick: (ZakuPluginRecord) -> Unit,
    onUninstallClick: (ZakuPluginRecord) -> Unit,
    modifier: Modifier = Modifier,
    blurSettings: FrostedBlurSettings = FrostedBlurSettings()
) {
    val colors = KestrelTheme.colors
    val blur = blurSettings
    val errorColor = Color(0xFFF87171)

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(colors.canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            AnisuFrostedCard(blurSettings = blur, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedRepoIcon(
                        media = repo.iconMedia,
                        contentDescription = "${repo.name} Icon",
                        size = 72.dp,
                        showMuteToggle = true
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = repo.name,
                            color = colors.textPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = repo.description,
                            color = colors.textSecondary,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${plugins.size} Providers · .zaku v${repo.manifestVersion}",
                            color = colors.accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (!repo.developers.isNullOrEmpty()) {
            item {
                Column {
                    Text(
                        text = "Community Developers",
                        color = colors.textPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(repo.developers.orEmpty(), key = { it.id }) { dev ->
                            DeveloperMediaChip(developer = dev)
                        }
                    }
                }
            }
        }

        items(plugins, key = { it.id }) { plugin ->
            AnisuFrostedCard(blurSettings = blur, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val iconToRender = plugin.iconMedia ?: repo.iconMedia
                    AnimatedRepoIcon(
                        media = iconToRender,
                        contentDescription = "${plugin.name} Icon",
                        size = 52.dp,
                        showMuteToggle = false
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = plugin.name,
                            color = colors.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${plugin.baseUrl.removePrefix("https://")} · v${plugin.version} · by @${plugin.developerId}",
                            color = colors.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    if (plugin.isInstalled) {
                        OutlinedButton(onClick = { onUninstallClick(plugin) }, shape = CircleShape) {
                            Text("Remove", color = errorColor, fontSize = 12.sp)
                        }
                    } else {
                        Button(
                            onClick = { onInstallClick(plugin) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.accent,
                                contentColor = colors.onAccent
                            )
                        ) {
                            Text("Install .zaku", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeveloperMediaChip(developer: ZakuCommunityDeveloper) {
    val colors = KestrelTheme.colors
    Row(
        modifier = Modifier
            .background(colors.surfaceLow, RoundedCornerShape(12.dp))
            .border(1.dp, colors.borderSubtle, RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedRepoIcon(
            media = (developer.profileMedia ?: ZakuIconMediaConfig()).copy(preferredShape = "circle"),
            contentDescription = developer.displayName,
            size = 44.dp,
            showMuteToggle = false
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = developer.displayName,
                color = colors.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "@${developer.handle} · ${developer.role}",
                color = colors.textSecondary,
                fontSize = 11.sp
            )
        }
    }
}
