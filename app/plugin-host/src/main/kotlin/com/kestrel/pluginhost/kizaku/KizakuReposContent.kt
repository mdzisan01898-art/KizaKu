// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.kizaku

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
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

private fun ZakuPluginRecord.hasUpdate(): Boolean =
    isInstalled && (installedVersionCode != null && versionCode > installedVersionCode)

/**
 * Phisher-Repo-style "Kizaku (.zaku) Repositories" download page:
 * - Real repo/owner avatar + provider count + "Install All" / "Update All" orange button
 * - Live search bar + category filter chips ("All", "Installed", "Updates", "Anime", "Movie", "Manga", "Novel")
 * - Live online updates (versionCode comparison with cache-busted plugins.json, reloads immediately on device!)
 * - Real website logos + Installed / Update badges + orange Download / Play / Delete controls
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
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var activeFilter by rememberSaveable { mutableStateOf("All") }
    var showAddForm by rememberSaveable { mutableStateOf(false) }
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

    fun updatePluginState(repoUrl: String, pluginId: String, installed: Boolean, installedCode: Int?) {
        val index = repos.indexOfFirst { it.url == repoUrl }
        if (index < 0) return
        val current = repos[index]
        repos[index] = current.copy(
            plugins = current.plugins.map {
                if (it.id == pluginId) it.copy(isInstalled = installed, installedVersionCode = installedCode) else it
            }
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
        showAddForm = false
        message = null
        refresh(url)
    }

    LaunchedEffect(Unit) {
        if (repos.isEmpty()) {
            ZakuRuntime.loadSavedRepos(context).forEach { repos.add(KizakuRepoState(it)) }
            repos.map { it.url }.forEach { refresh(it) }
        }
    }

    fun installOrUpdate(repoUrl: String, record: ZakuPluginRecord) {
        scope.launch {
            val wasUpdate = record.hasUpdate()
            busyPluginIds.add(record.id)
            val result = manager.installPlugin(record)
            busyPluginIds.remove(record.id)
            result.onSuccess {
                updatePluginState(repoUrl, record.id, true, record.versionCode)
                message = if (wasUpdate) "${record.name} updated to v${record.version}!" else "${record.name} installed."
            }
            result.onFailure { err ->
                message = "Failed: ${err.message ?: "unknown error"}"
            }
        }
    }

    fun installAll(repo: KizakuRepoState) {
        val pending = repo.plugins.filter { !it.isInstalled || it.hasUpdate() }
        if (pending.isEmpty()) return
        scope.launch {
            pending.forEach { rec ->
                if (!busyPluginIds.contains(rec.id)) {
                    busyPluginIds.add(rec.id)
                    manager.installPlugin(rec).onSuccess {
                        updatePluginState(repo.url, rec.id, true, rec.versionCode)
                    }
                    busyPluginIds.remove(rec.id)
                }
            }
            message = "Installed / updated ${pending.size} provider${if (pending.size == 1) "" else "s"}."
        }
    }

    fun uninstall(repoUrl: String, record: ZakuPluginRecord) {
        scope.launch {
            manager.uninstallPlugin(record)
            updatePluginState(repoUrl, record.id, false, null)
            message = "${record.name} removed."
        }
    }

    val allPlugins = repos.flatMap { r -> r.plugins.map { r to it } }
    val allCategories = remember(repos.toList()) {
        val dynamicCats = repos.flatMap { it.plugins }
            .flatMap { it.categories.orEmpty() }
            .map { it.replaceFirstChar { c -> c.uppercase() } }
            .distinct()
        listOf("All", "Installed", "Updates") + dynamicCats
    }
    val hasOfficialRepo = repos.any { it.url.equals(ZakuRuntime.OFFICIAL_REPO_URL, ignoreCase = true) }
    val errorColor = Color(0xFFF87171)

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        flingBehavior = rememberKestrelFling(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Repository Summary Cards (exact Phisher Repo header card style!)
        items(repos.toList(), key = { "hdr_${it.url}" }) { repo ->
            val manifest = repo.manifest
            val pendingCount = repo.plugins.count { !it.isInstalled || it.hasUpdate() }
            val updateCount = repo.plugins.count { it.hasUpdate() }
            AnisuFrostedCard(blurSettings = blur, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedRepoIcon(
                        media = manifest?.developers?.firstOrNull()?.profileMedia ?: manifest?.iconMedia,
                        contentDescription = manifest?.name ?: "Repo logo",
                        size = 50.dp,
                        showMuteToggle = false
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "${manifest?.name?.ifBlank { null } ?: "Kizaku Repo"} • ${repo.plugins.size} providers",
                            color = colors.textPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (updateCount > 0) "$updateCount update${if (updateCount == 1) "" else "s"} ready!"
                            else manifest?.description?.ifBlank { null } ?: repo.url,
                            color = if (updateCount > 0) accent else colors.textSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    if (repo.loading) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = accent)
                    } else if (pendingCount > 0) {
                        Button(
                            onClick = { installAll(repo) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = if (updateCount > 0) "Update All" else "Install All",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        // 2. Search Bar + Action Row (Copy / Refresh / Add Repo)
        item(key = "zaku_search_bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(colors.surfaceLow.copy(alpha = 0.85f))
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Outlined.Search, contentDescription = null, tint = colors.textSecondary, modifier = Modifier.size(20.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text("Search .zaku providers...", color = colors.textMuted, fontSize = 14.sp)
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = colors.textPrimary, fontSize = 14.sp),
                            cursorBrush = SolidColor(accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                IconButton(
                    onClick = { showAddForm = !showAddForm },
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceLow.copy(alpha = 0.85f))
                        .border(1.dp, if (showAddForm) accent else colors.borderSubtle, CircleShape)
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "Add repo", tint = if (showAddForm) accent else colors.textPrimary)
                }
                IconButton(
                    onClick = { repos.map { it.url }.forEach { refresh(it) } },
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceLow.copy(alpha = 0.85f))
                        .border(1.dp, colors.borderSubtle, CircleShape)
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Check updates", tint = colors.textPrimary)
                }
            }
        }

        // 3. Expandable Add Repo Form (auto-open when no repos added yet)
        if (showAddForm || repos.isEmpty()) {
            item(key = "zaku_add_form") {
                AnisuFrostedCard(blurSettings = blur, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Add a Kizaku (.zaku) Repository", color = colors.textPrimary, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            placeholder = { Text("https://github.com/mdzisan01898-art/KizaKu-extensions", fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = colors.textPrimary,
                                unfocusedTextColor = colors.textPrimary,
                                cursorColor = accent,
                                focusedBorderColor = accent,
                                unfocusedBorderColor = colors.borderSubtle,
                                focusedPlaceholderColor = colors.textMuted,
                                unfocusedPlaceholderColor = colors.textMuted
                            )
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(
                                onClick = { addRepoUrl(input) },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = onAccent)
                            ) {
                                Text("Add repository", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            }
                            if (!hasOfficialRepo) {
                                Box(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(colors.surfaceHigh)
                                        .border(1.dp, accent.copy(alpha = 0.5f), CircleShape)
                                        .clickable { addRepoUrl(ZakuRuntime.OFFICIAL_REPO_URL) }
                                        .padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Text("Official Repo", color = accent, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Horizontal Filter Chips (exact Phisher Repo style!)
        if (allPlugins.isNotEmpty()) {
            item(key = "zaku_chips") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(allCategories, key = { it }) { chip ->
                        val active = activeFilter == chip
                        val updateBadge = if (chip == "Updates") allPlugins.count { it.second.hasUpdate() } else 0
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) accent else colors.surfaceLow.copy(alpha = 0.85f))
                                .border(1.dp, if (active) accent else colors.borderSubtle, RoundedCornerShape(12.dp))
                                .clickable { activeFilter = chip }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = if (updateBadge > 0) "$chip ($updateBadge)" else chip,
                                color = if (active) onAccent else colors.textPrimary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        val note = message
        if (note != null) {
            item(key = "zaku_note") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                ) {
                    Text(text = note, color = colors.textPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // 5. Filtered Provider Rows (exact Phisher Repo card layout!)
        val filtered = allPlugins.filter { (_, p) ->
            val q = searchQuery.trim().lowercase(Locale.US)
            val matchQ = q.isEmpty() || p.name.lowercase(Locale.US).contains(q) || p.description.lowercase(Locale.US).contains(q)
            val matchF = when (activeFilter) {
                "All" -> true
                "Installed" -> p.isInstalled
                "Updates" -> p.hasUpdate()
                else -> p.categories.orEmpty().any { it.equals(activeFilter, true) }
            }
            matchQ && matchF
        }

        items(filtered, key = { (r, p) -> "${r.url}::${p.id}" }) { (repo, plugin) ->
            val isBusy = busyPluginIds.contains(plugin.id)
            val hasUpd = plugin.hasUpdate()
            val repoName = repo.manifest?.name?.ifBlank { null } ?: "Kizaku"
            val metaLine = buildList {
                add(plugin.language.uppercase(Locale.US))
                plugin.categories.orEmpty().take(2).forEach { add(it) }
                add("v${plugin.version}")
                add(repoName)
            }.joinToString(" • ")

            AnisuFrostedCard(blurSettings = blur, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AnimatedRepoIcon(
                        media = plugin.iconMedia ?: repo.manifest?.iconMedia,
                        contentDescription = plugin.name,
                        size = 48.dp,
                        showMuteToggle = false
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = plugin.name,
                                color = colors.textPrimary,
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (hasUpd) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(accent.copy(alpha = 0.22f))
                                        .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text("Update", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            } else if (plugin.isInstalled) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(accent.copy(alpha = 0.16f))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text("Installed", color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Text(
                            text = metaLine,
                            color = colors.textSecondary,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (plugin.description.isNotBlank()) {
                            Text(
                                text = plugin.description,
                                color = colors.textMuted,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    when {
                        isBusy -> {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp, color = accent)
                        }
                        hasUpd -> {
                            IconButton(onClick = { installOrUpdate(repo.url, plugin) }) {
                                Icon(Icons.Outlined.SystemUpdate, contentDescription = "Update", tint = accent)
                            }
                            IconButton(onClick = { uninstall(repo.url, plugin) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove", tint = errorColor)
                            }
                        }
                        plugin.isInstalled -> {
                            IconButton(onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("repo", repo.url))
                                message = "Copied repository URL."
                            }) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = "Active", tint = accent)
                            }
                            IconButton(onClick = { uninstall(repo.url, plugin) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove", tint = errorColor)
                            }
                        }
                        else -> {
                            IconButton(onClick = { installOrUpdate(repo.url, plugin) }) {
                                Icon(Icons.Outlined.Download, contentDescription = "Install", tint = accent)
                            }
                        }
                    }
                }
            }
        }

        // 6. Repo errors / quick remove footer
        repos.filter { it.error != null }.forEach { bad ->
            item(key = "err_${bad.url}") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(errorColor.copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${bad.url}: ${bad.error}",
                        color = errorColor,
                        fontSize = 11.5.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = {
                        repos.removeAll { it.url == bad.url }
                        ZakuRuntime.saveRepos(context, repos.map { it.url })
                    }) {
                        Icon(Icons.Outlined.DeleteOutline, "Remove", tint = errorColor, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
