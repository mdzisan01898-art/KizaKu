package com.kestrel.pluginhost.kizaku

import android.content.Context

/** One shared engine + repo manager for the whole app, and the saved list of repo URLs. */
object ZakuRuntime {
    private const val PREFS = "kizaku_repos"
    private const val KEY_URLS = "urls"

    const val OFFICIAL_REPO_URL =
        "https://raw.githubusercontent.com/mdzisan01898-art/KizaKu-extensions/main/repo.json"

    @Volatile private var engineInstance: ZakuEngine? = null
    @Volatile private var managerInstance: ZakuRepoManager? = null

    fun engine(context: Context): ZakuEngine =
        engineInstance ?: synchronized(this) {
            engineInstance ?: ZakuEngine(context.applicationContext).also { engineInstance = it }
        }

    fun manager(context: Context): ZakuRepoManager =
        managerInstance ?: synchronized(this) {
            managerInstance ?: ZakuRepoManager(engine(context)).also { managerInstance = it }
        }

    fun loadSavedRepos(context: Context): List<String> {
        val raw = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_URLS, "")
            .orEmpty()
        return raw.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun saveRepos(context: Context, urls: List<String>) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_URLS, urls.joinToString("\n"))
            .apply()
    }

    /**
     * Accepts:
     * - "https://github.com/owner/repo" -> raw.githubusercontent.com/owner/repo/main/repo.json
     * - "user.github.io/Kizaku-repo" -> https://user.github.io/Kizaku-repo/repo.json
     * - full ".../repo.json" URL
     */
    fun normalizeRepoUrl(input: String): String {
        var url = input.trim()
        if (url.isEmpty()) return ""
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "https://$url"
        val ghMatch = Regex("^https?://github\\.com/([^/]+)/([^/?#]+?)(?:\\.git)?(?:/(?:tree|blob)/([^/]+)(?:/(.*))?)?/?$").find(url)
        if (ghMatch != null) {
            val owner = ghMatch.groupValues[1]
            val repo = ghMatch.groupValues[2]
            val branch = ghMatch.groupValues[3].ifBlank { "main" }
            val sub = ghMatch.groupValues[4].trim('/')
            val base = "https://raw.githubusercontent.com/$owner/$repo/$branch"
            return if (sub.endsWith(".json")) "$base/$sub"
            else if (sub.isNotBlank()) "$base/$sub/repo.json"
            else "$base/repo.json"
        }
        if (!url.substringAfterLast('/').endsWith(".json")) {
            url = url.trimEnd('/') + "/repo.json"
        }
        return url
    }
}
