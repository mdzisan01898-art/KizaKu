// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.pluginhost.hikari

import android.util.Log
import java.io.File
import java.security.MessageDigest
import java.util.zip.Adler32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Inspects `.hiki` DEX `method_ids` and `proto_ids` tables and applies the ART-safe
 * `Lorg/json/JSONObject;` -> `Lorg/json/JSONObjecu;` shim ONLY when the DEX actually invokes
 * a non-standard `JSONObject.put(Ljava/lang/Object;...)` overload.
 *
 * Plugins that only use standard Android `org.json.JSONObject` signatures stay untouched.
 */
internal object HikariDexJsonPatcher {
    private const val TAG = "HikariDexJsonPatcher"
    private const val PATCHER_VERSION = "v3"
    private val OLD_DESC = "Lorg/json/JSONObject;".toByteArray(Charsets.US_ASCII)
    private val NEW_DESC = "Lorg/json/JSONObjecu;".toByteArray(Charsets.US_ASCII)

    fun prepareLoadableArchive(sourceArchive: File, dexOutDir: File, stamp: String): File {
        val cachedPatched = File(dexOutDir, "patched_${PATCHER_VERSION}_${stamp.hashCode().toUInt()}.hiki")
        if (cachedPatched.exists() && cachedPatched.length() > 0L) {
            runCatching { cachedPatched.setReadOnly() }
            return cachedPatched
        }

        val needsPatch = runCatching { archiveNeedsPatch(sourceArchive) }.getOrDefault(false)
        if (!needsPatch) {
            runCatching { sourceArchive.setReadOnly() }
            return sourceArchive
        }

        return runCatching {
            val tmpOut = File(dexOutDir, "${cachedPatched.name}.tmp")
            ZipFile(sourceArchive).use { zipIn ->
                ZipOutputStream(tmpOut.outputStream().buffered()).use { zipOut ->
                    val entries = zipIn.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        val rawBytes = zipIn.getInputStream(entry).use { it.readBytes() }
                        val outBytes = if (isDexEntry(entry.name) && dexHasNonStandardJsonPut(rawBytes)) {
                            patchDexBytes(rawBytes)
                        } else {
                            rawBytes
                        }
                        val nextEntry = ZipEntry(entry.name)
                        zipOut.putNextEntry(nextEntry)
                        zipOut.write(outBytes)
                        zipOut.closeEntry()
                    }
                }
            }
            if (cachedPatched.exists()) {
                cachedPatched.setWritable(true)
                cachedPatched.delete()
            }
            check(tmpOut.renameTo(cachedPatched)) { "Failed to stage patched Hikari DEX archive" }
            runCatching { cachedPatched.setReadOnly() }
            Log.i(TAG, "Applied ART-safe JSONObjecu shim to ${sourceArchive.name}")
            cachedPatched
        }.getOrElse { err ->
            Log.w(TAG, "Falling back to unpatched ${sourceArchive.name}: ${err.message}")
            runCatching { sourceArchive.setReadOnly() }
            sourceArchive
        }
    }

    private fun isDexEntry(name: String): Boolean =
        name.startsWith("classes") && name.endsWith(".dex", ignoreCase = true)

    private fun archiveNeedsPatch(file: File): Boolean {
        ZipFile(file).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (!isDexEntry(entry.name)) continue
                val dex = zip.getInputStream(entry).use { it.readBytes() }
                if (dexHasNonStandardJsonPut(dex)) {
                    return true
                }
            }
        }
        return false
    }

    /**
     * Accurately checks DEX `method_ids` for `Lorg/json/JSONObject;->put(Ljava/lang/Object;...)`
     * instead of blindly patching every plugin that mentions `JSONObject`.
     */
    private fun dexHasNonStandardJsonPut(dex: ByteArray): Boolean {
        if (dex.size < 0x70) return false
        if (dex[0] != 'd'.code.toByte() || dex[1] != 'e'.code.toByte() || dex[2] != 'x'.code.toByte()) {
            return false
        }

        val stringIdsSize = readLeInt(dex, 0x38)
        val stringIdsOff = readLeInt(dex, 0x3C)
        val typeIdsSize = readLeInt(dex, 0x40)
        val typeIdsOff = readLeInt(dex, 0x44)
        val protoIdsSize = readLeInt(dex, 0x48)
        val protoIdsOff = readLeInt(dex, 0x4C)
        val methodIdsSize = readLeInt(dex, 0x58)
        val methodIdsOff = readLeInt(dex, 0x5C)

        if (stringIdsSize <= 0 || typeIdsSize <= 0 || protoIdsSize <= 0 || methodIdsSize <= 0) {
            return false
        }
        if (stringIdsOff + stringIdsSize * 4 > dex.size ||
            typeIdsOff + typeIdsSize * 4 > dex.size ||
            protoIdsOff + protoIdsSize * 12 > dex.size ||
            methodIdsOff + methodIdsSize * 8 > dex.size
        ) {
            return false
        }

        fun getTypeDesc(typeIdx: Int): String? {
            if (typeIdx !in 0 until typeIdsSize) return null
            val strIdx = readLeInt(dex, typeIdsOff + typeIdx * 4)
            if (strIdx !in 0 until stringIdsSize) return null
            return readDexStringAt(dex, readLeInt(dex, stringIdsOff + strIdx * 4))
        }

        for (i in 0 until methodIdsSize) {
            val base = methodIdsOff + i * 8
            val classIdx = readLeUnsignedShort(dex, base)
            val protoIdx = readLeUnsignedShort(dex, base + 2)
            val nameIdx = readLeInt(dex, base + 4)

            if (getTypeDesc(classIdx) != "Lorg/json/JSONObject;") continue
            if (nameIdx !in 0 until stringIdsSize) continue
            val methodName = readDexStringAt(dex, readLeInt(dex, stringIdsOff + nameIdx * 4))
            if (methodName != "put") continue
            if (protoIdx !in 0 until protoIdsSize) continue

            val paramsOff = readLeInt(dex, protoIdsOff + protoIdx * 12 + 8)
            if (paramsOff <= 0 || paramsOff + 4 > dex.size) continue
            val paramCount = readLeInt(dex, paramsOff)
            if (paramCount >= 1 && paramsOff + 4 + paramCount * 2 <= dex.size) {
                val firstParamTypeIdx = readLeUnsignedShort(dex, paramsOff + 4)
                if (getTypeDesc(firstParamTypeIdx) == "Ljava/lang/Object;") {
                    return true
                }
            }
        }
        return false
    }

    private fun patchDexBytes(dex: ByteArray): ByteArray {
        val stringIdsSize = readLeInt(dex, 0x38)
        val stringIdsOff = readLeInt(dex, 0x3C)
        if (stringIdsSize <= 0 || stringIdsOff <= 0 || stringIdsOff + stringIdsSize * 4 > dex.size) {
            return dex
        }

        var targetIndex = -1
        var targetDataOff = -1
        for (idx in 0 until stringIdsSize) {
            val strDataOff = readLeInt(dex, stringIdsOff + idx * 4)
            if (strDataOff <= 0 || strDataOff >= dex.size) continue
            val (strLen, payloadStart) = readUleb128(dex, strDataOff)
            if (strLen == OLD_DESC.size && matchesAt(dex, payloadStart, OLD_DESC)) {
                targetIndex = idx
                targetDataOff = payloadStart
                break
            }
        }

        if (targetIndex < 0 || targetDataOff < 0) return dex

        val nextStr = if (targetIndex + 1 < stringIdsSize) {
            readDexStringAt(dex, readLeInt(dex, stringIdsOff + (targetIndex + 1) * 4))
        } else null
        val prevStr = if (targetIndex - 1 >= 0) {
            readDexStringAt(dex, readLeInt(dex, stringIdsOff + (targetIndex - 1) * 4))
        } else null

        val patchedStr = "Lorg/json/JSONObjecu;"
        if (prevStr != null && prevStr >= patchedStr) return dex
        if (nextStr != null && patchedStr >= nextStr) return dex

        val copy = dex.copyOf()
        System.arraycopy(NEW_DESC, 0, copy, targetDataOff, NEW_DESC.size)

        val sha1 = MessageDigest.getInstance("SHA-1").apply {
            update(copy, 32, copy.size - 32)
        }.digest()
        System.arraycopy(sha1, 0, copy, 12, 20)

        val adler = Adler32().apply {
            update(copy, 12, copy.size - 12)
        }.value.toInt()
        writeLeInt(copy, 8, adler)
        return copy
    }

    private fun readDexStringAt(dex: ByteArray, offset: Int): String? {
        if (offset <= 0 || offset >= dex.size) return null
        val (_, payloadStart) = readUleb128(dex, offset)
        var end = payloadStart
        while (end < dex.size && dex[end] != 0.toByte()) end++
        return String(dex, payloadStart, (end - payloadStart).coerceAtLeast(0), Charsets.UTF_8)
    }

    private fun readUleb128(data: ByteArray, start: Int): Pair<Int, Int> {
        var result = 0
        var shift = 0
        var pos = start
        while (pos < data.size) {
            val b = data[pos].toInt() and 0xFF
            pos++
            result = result or ((b and 0x7F) shl shift)
            if ((b and 0x80) == 0) break
            shift += 7
        }
        return result to pos
    }

    private fun readLeUnsignedShort(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8)

    private fun readLeInt(data: ByteArray, offset: Int): Int =
        (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)

    private fun writeLeInt(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value and 0xFF).toByte()
        data[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        data[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        data[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }

    private fun matchesAt(haystack: ByteArray, offset: Int, needle: ByteArray): Boolean {
        if (offset < 0 || offset + needle.size > haystack.size) return false
        for (i in needle.indices) {
            if (haystack[offset + i] != needle[i]) return false
        }
        return true
    }
}
