// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.kizaku

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddCircleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kestrel.core.designsystem.AnisuFrostedCard
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.rememberKestrelFling
import com.kestrel.domain.model.FrostedBlurSettings
import kotlinx.coroutines.launch
import java.util.Locale

private data class KizakuRepoState(
    val url: String,
    val loading: Boolean = true,
    val manifest: ZakuRepoManifest? = null,
    val plugins: List<ZakuPluginRecord> = emptyList(),
    val error: String? = null
)

/**
 * "Kizaku (.zaku) Repositories" download page styled directly with KizaKu's active
 * frosted-glass surface, dynamic backdrop tint, and theme accent colors.
 */
@Composable
fun KizakuReposContent(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    blurSettings: FrostedBlurSettings = FrostedBlurSettings(),
    accent: Color = KestrelTheme.colors.accent,
    onAccent: Color = KestrelTheme.colors.onAccent
) {
    val context = LocalContext.current.applicationContext
    val manager = remember { ZakuRuntime.manager(context) }
    val colors = KestrelTheme.colors
    val blur = blurSettings
    val scope = rememberCoroutineScope()

    val repos = remember { mutableStateListOf<KizakuRepoState>() }
    val busyPluginIds = remember { mutableStateListOf<String>() }
    var input by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }

    fun refresh(url: String) {
        scope.launch {
            val before = repos.indexOfFirst { it.url == url }
            if (before < 0) return@launch
            repos[before] = repos[before].copy(loading = true, error = null)

            val result = manager.fetchRepository(url)

            val index = repos.indexOfFirst { it.url == url }
            if (index < 0) return@launch
            val current = repos[index]
            repos[index] = result.fold(
                onSuccess = { pair ->
                    current.copy(loading = false, manifest = pair.first, plugins = pair.second, error = null)
                },
                onFailure = { err ->
                    current.copy(loading = false, error = err.message ?: "Could not load this repository")
                }
            )
        }
    }

    fun setInstalled(repoUrl: String, pluginId: String, installed: Boolean) {
        val index = repos.indexOfFirst { it.url == repoUrl }
        if (index < 0) return
        val current = repos[index]
        repos[index] = current.copy(
            plugins = current.plugins.map { if (it.id == pluginId) it.copy(isInstalled = installed) else it }
        )
    }

    fun addRepoUrl(rawUrl: String) {
        val url = ZakuRuntime.normalizeRepoUrl(rawUrl)
        if (url.isEmpty()) {
            message = "Paste a repository link first."
            return
        }
        if (repos.any { it.url == url }) {
            message = "This repository is already added."
            return
        }
        repos.add(KizakuRepoState(url))
        ZakuRuntime.saveRepos(context, repos.map { it.url })
        input = ""
        message = null
        refresh(url)
    }

    LaunchedEffect(Unit) {
        if (repos.isEmpty()) {
            ZakuRuntime.loadSavedRepos(context).forEach { repos.add(KizakuRepoState(it)) }
            repos.map { it.url }.forEach { refresh(it) }
        }
    }

    fun install(repoUrl: String, record: ZakuPluginRecord) {
        scope.launch {
            busyPluginIds.add(record.id)
            val result = manager.installPlugin(record)
            busyPluginIds.remove(record.id)
            result.onSuccess {
                setInstalled(repoUrl, record.id, true)
                message = "${record.name} installed — now available in the provider bar."
            }
            result.onFailure { err ->
                message = "Install failed: ${err.message ?: "unknown error"}"
            }
        }
    }

    fun uninstall(repoUrl: String, record: ZakuPluginRecord) {
        scope.launch {
            manager.uninstallPlugin(record)
            setInstalled(repoUrl, record.id, false)
            message = "${record.name} removed."
        }
    }

    val hasOfficialRepo = repos.any {
        it.url.equals(ZakuRuntime.OFFICIAL_REPO_URL, ignoreCase = true)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        flingBehavior = rememberKestrelFling(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "zaku_add_card") {
            AnisuFrostedCard(
                blurSettings = blur,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(accent.copy(alpha = 0.16f))
                                .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Extension,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Add a Kizaku repository",
                                color = colors.textPrimary,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Supports Movie, Anime, Manga & Novel .zaku extensions",
                                color = colors.textSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }

                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        placeholder = {
                            Text(
                                "https://github.com/mdzisan01898-art/KizaKu-extensions",
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary,
                            cursorColor = accent,
                            focusedBorderColor = accent,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedPlaceholderColor = colors.textMuted,
                            unfocusedPlaceholderColor = colors.textMuted,
                            focusedContainerColor = colors.surface.copy(alpha = 0.45f),
                            unfocusedContainerColor = colors.surface.copy(alpha = 0.30f)
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { addRepoUrl(input) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accent,
                                contentColor = onAccent
                            ),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Text("Add repository", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }

                        if (!hasOfficialRepo) {
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surfaceHigh.copy(alpha = 0.72f))
                                    .border(1.dp, accent.copy(alpha = 0.40f), CircleShape)
                                    .clickable { addRepoUrl(ZakuRuntime.OFFICIAL_REPO_URL) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AddCircleOutline,
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Official Repo",
                                    color = colors.textPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        val note = message
        if (note != null) {
            item(key = "zaku_status_note") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .border(1.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = note,
                        color = colors.textPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        if (repos.isEmpty()) {
            item(key = "zaku_empty") {
                AnisuFrostedCard(
                    blurSettings = blur,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Extension,
                            contentDescription = null,
                            tint = accent.copy(alpha = 0.75f),
                            modifier = Modifier.size(34.dp)
                        )
                        Text(
                            text = "No .zaku repositories yet",
                            color = colors.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Tap \"Official Repo\" above to load MangaFire, AnimePahe, Movie & Novel extensions — or paste your own repository URL.",
                            color = colors.textSecondary,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }
        }

        items(repos.toList(), key = { it.url }) { repo ->
            KizakuRepoCard(
                repo = repo,
                blurSettings = blur,
                accent = accent,
                onAccent = onAccent,
                busyPluginIds = busyPluginIds.toList(),
                onRefresh = { refresh(repo.url) },
                onRemoveRepo = {
                    repos.removeAll { it.url == repo.url }
                    ZakuRuntime.saveRepos(context, repos.map { it.url })
                },
                onInstall = { install(repo.url, it) },
                onUninstall = { uninstall(repo.url, it) }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KizakuRepoCard(
    repo: KizakuRepoState,
    blurSettings: FrostedBlurSettings,
    accent: Color,
    onAccent: Color,
    busyPluginIds: List<String>,
    onRefresh: () -> Unit,
    onRemoveRepo: () -> Unit,
    onInstall: (ZakuPluginRecord) -> Unit,
    onUninstall: (ZakuPluginRecord) -> Unit
) {
    val colors = KestrelTheme.colors
    val blur = blurSettings
    val manifest = repo.manifest
    val errorColor = Color(0xFFF87171)

    AnisuFrostedCard(
        blurSettings = blur,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AnimatedRepoIcon(
                    media = manifest?.iconMedia,
                    contentDescription = manifest?.name ?: "Repository icon",
                    size = 54.dp,
                    showMuteToggle = true
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = manifest?.name?.ifBlank { null } ?: "Kizaku repository",
                        color = colors.textPrimary,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = manifest?.description?.ifBlank { null } ?: repo.url,
                        color = colors.textSecondary,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (repo.plugins.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${repo.plugins.size} extension${if (repo.plugins.size == 1) "" else "s"} available",
                            color = accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Refresh", tint = colors.textSecondary)
                }
                IconButton(onClick = onRemoveRepo) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove repository", tint = errorColor)
                }
            }

            if (repo.loading) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = accent
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Loading providers...", color = colors.textSecondary, fontSize = 12.sp)
                }
            }

            val error = repo.error
            if (error != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(text = error, color = errorColor, fontSize = 12.sp)
            }

            repo.plugins.forEach { plugin ->
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.surface.copy(alpha = 0.55f))
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedRepoIcon(
                        media = plugin.iconMedia ?: manifest?.iconMedia,
                        contentDescription = plugin.name,
                        size = 46.dp,
                        showMuteToggle = false
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = plugin.name,
                            color = colors.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "v${plugin.version} · ${plugin.baseUrl.removePrefix("https://").removePrefix("http://").trimEnd('/')}",
                            color = colors.textSecondary,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val cats = plugin.categories.orEmpty().take(3)
                        if (cats.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                cats.forEach { cat ->
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(accent.copy(alpha = 0.14f))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = cat.uppercase(Locale.US),
                                            color = accent,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    when {
                        busyPluginIds.contains(plugin.id) -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp,
                                color = accent
                            )
                        }
                        plugin.isInstalled -> {
                            OutlinedButton(
                                onClick = { onUninstall(plugin) },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Remove", color = errorColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        else -> {
                            Button(
                                onClick = { onInstall(plugin) },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = accent,
                                    contentColor = onAccent
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text("Install", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
