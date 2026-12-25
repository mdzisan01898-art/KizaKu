package com.kestrel.pluginhost.kizaku

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.kizaku.sdk.ZakuProvider
import dalvik.system.DexClassLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Installs and loads `.zaku` provider packages.
 * A .zaku file is a zip: manifest.json + classes.dex (or classes.jar as a fallback).
 */
class ZakuEngine(private val context: Context) {

    private val mutex = Mutex()
    private val gson = Gson()
    private val loadedProviders = ConcurrentHashMap<String, ZakuProvider>()
    private val loadedRecords = ConcurrentHashMap<String, ZakuPluginRecord>()
    private val _providersFlow = MutableStateFlow<List<Pair<ZakuPluginRecord, ZakuProvider>>>(emptyList())
    val providersFlow: StateFlow<List<Pair<ZakuPluginRecord, ZakuProvider>>> = _providersFlow.asStateFlow()

    private val recordsFile: File
        get() = File(context.filesDir, "kizaku/installed_records.json").apply { parentFile?.mkdirs() }

    private fun publishState() {
        _providersFlow.value = loadedRecords.entries.mapNotNull { (id, rec) ->
            loadedProviders[id]?.let { rec to it }
        }
    }

    private fun saveRecordsLocked() {
        runCatching {
            val clean = loadedRecords.values.map { it.copy(isInstalled = true) }
            recordsFile.writeText(gson.toJson(clean))
        }
    }

    fun getSavedRecords(): List<ZakuPluginRecord> = runCatching {
        if (!recordsFile.exists()) return emptyList()
        val type = object : TypeToken<List<ZakuPluginRecord>>() {}.type
        gson.fromJson<List<ZakuPluginRecord>>(recordsFile.readText(), type).orEmpty()
    }.getOrDefault(emptyList())

    private val zakuStoreDir: File
        get() = File(context.filesDir, "kizaku/packages").apply { mkdirs() }

    private val zakuOptDir: File
        get() = File(context.codeCacheDir, "kizaku/dex_opt").apply { mkdirs() }

    fun getInstalledPackageFile(pluginId: String): File =
        File(zakuStoreDir, "$pluginId.zaku")

    fun isInstalled(pluginId: String): Boolean =
        getInstalledPackageFile(pluginId).exists()

    fun getInstalledVersionCode(pluginId: String): Int? =
        loadedRecords[pluginId]?.installedVersionCode
            ?: loadedRecords[pluginId]?.versionCode
            ?: getSavedRecords().firstOrNull { it.id == pluginId }?.let { it.installedVersionCode ?: it.versionCode }

    suspend fun installAndLoad(
        record: ZakuPluginRecord,
        archiveBytes: ByteArray
    ): Result<ZakuProvider> = withContext(Dispatchers.IO) {
        runCatching {
            mutex.withLock {
                if (record.sha256.isNotBlank() && !record.sha256.startsWith("COMPUTED")) {
                    val actualHash = sha256Hex(archiveBytes)
                    require(actualHash.equals(record.sha256, ignoreCase = true)) {
                        "Checksum mismatch for ${record.name} (.zaku)"
                    }
                }

                val targetFile = getInstalledPackageFile(record.id)
                targetFile.writeBytes(archiveBytes)

                val instance = loadFromDisk(targetFile, record)
                loadedRecords[record.id] = record.copy(isInstalled = true, installedVersionCode = record.versionCode)
                saveRecordsLocked()
                publishState()
                instance
            }
        }
    }

    suspend fun reloadAllInstalled(): List<Pair<ZakuPluginRecord, ZakuProvider>> = withContext(Dispatchers.IO) {
        mutex.withLock {
            for (rec in getSavedRecords()) {
                if (loadedProviders.containsKey(rec.id)) continue
                val file = getInstalledPackageFile(rec.id)
                if (!file.exists()) continue
                runCatching {
                    loadFromDisk(file, rec)
                    loadedRecords[rec.id] = rec.copy(isInstalled = true)
                }
            }
            publishState()
            _providersFlow.value
        }
    }

    suspend fun loadInstalled(record: ZakuPluginRecord): Result<ZakuProvider> =
        withContext(Dispatchers.IO) {
            runCatching {
                loadedProviders[record.id]?.let { return@runCatching it }
                mutex.withLock {
                    loadedProviders[record.id]?.let { return@withLock it }
                    val file = getInstalledPackageFile(record.id)
                    require(file.exists()) { "Package ${record.id}.zaku is not installed." }
                    loadFromDisk(file, record)
                }
            }
        }

    fun unload(pluginId: String) {
        loadedProviders.remove(pluginId)
        loadedRecords.remove(pluginId)
        getInstalledPackageFile(pluginId).delete()
        File(zakuOptDir, "${pluginId}_code.jar").apply {
            setWritable(true)
            delete()
        }
        saveRecordsLocked()
        publishState()
    }

    fun getActiveProviders(): List<ZakuProvider> =
        loadedProviders.values.toList()

    private fun loadFromDisk(zakuFile: File, record: ZakuPluginRecord): ZakuProvider {
        val codeFile = File(zakuOptDir, "${record.id}_code.jar")
        // Android 14+ refuses to load a dex file that is still writable, and a read-only file
        // from an earlier load cannot be overwritten, so remove it first.
        if (codeFile.exists()) {
            codeFile.setWritable(true)
            codeFile.delete()
        }

        ZipFile(zakuFile).use { zip ->
            val dexEntry = zip.getEntry("classes.dex")
            val jarEntry = zip.getEntry("classes.jar")
            when {
                dexEntry != null -> {
                    // DexClassLoader wants a jar/zip that holds classes.dex, so wrap it.
                    ZipOutputStream(codeFile.outputStream()).use { zos ->
                        zos.putNextEntry(ZipEntry("classes.dex"))
                        zip.getInputStream(dexEntry).use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
                jarEntry != null -> {
                    zip.getInputStream(jarEntry).use { input ->
                        codeFile.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                else -> error("Invalid .zaku package: missing classes.dex or classes.jar")
            }
        }
        codeFile.setReadOnly()

        val classLoader = DexClassLoader(
            codeFile.absolutePath,
            zakuOptDir.absolutePath,
            null,
            context.classLoader
        )

        val providerClass = try {
            classLoader.loadClass(record.entryClass)
        } catch (e: ClassNotFoundException) {
            throw IllegalStateException(
                "Class ${record.entryClass} not found in ${record.name}.zaku " +
                    "(the package may contain JVM classes instead of classes.dex)",
                e
            )
        }
        val instance = providerClass.getDeclaredConstructor().newInstance() as? ZakuProvider
            ?: error("${record.entryClass} does not extend com.kizaku.sdk.ZakuProvider")

        loadedProviders[record.id] = instance
        return instance
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
}
