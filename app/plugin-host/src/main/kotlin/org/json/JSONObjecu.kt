// SPDX-License-Identifier: GPL-3.0-or-later
package org.json

/**
 * Drop-in runtime subclass of Android's system [JSONObject] for `.hiki` DEX plugins that were
 * compiled against a non-standard `org.json.JSONObject.put(Object, String): Unit` helper.
 *
 * Includes covariant overrides for standard `put(...)` methods returning [JSONObjecu] so patched
 * DEX payloads never throw `NoSuchMethodError` on chained `put` calls.
 */
open class JSONObjecu : JSONObject {

    constructor() : super()

    constructor(json: String) : super(json)

    constructor(copyFrom: Map<*, *>) : super(copyFrom)

    constructor(source: JSONObject) : super() {
        val it = source.keys()
        while (it.hasNext()) {
            val k = it.next()
            val v = source.opt(k)
            val mapped = if (v is JSONObject && v !is JSONObjecu) JSONObjecu(v) else v
            super.put(k, mapped)
        }
    }

    open fun put(key: Any?, value: String?) {
        val normalizedKey = key?.toString() ?: return
        super.put(normalizedKey, value)
    }

    open fun put(key: Any?, value: Any?) {
        val normalizedKey = key?.toString() ?: return
        val mapped = if (value is JSONObject && value !is JSONObjecu) JSONObjecu(value) else value
        super.put(normalizedKey, mapped)
    }

    override fun put(name: String, value: Boolean): JSONObjecu {
        super.put(name, value)
        return this
    }

    override fun put(name: String, value: Double): JSONObjecu {
        super.put(name, value)
        return this
    }

    override fun put(name: String, value: Int): JSONObjecu {
        super.put(name, value)
        return this
    }

    override fun put(name: String, value: Long): JSONObjecu {
        super.put(name, value)
        return this
    }

    override fun put(name: String, value: Any?): JSONObjecu {
        val mapped = if (value is JSONObject && value !is JSONObjecu) JSONObjecu(value) else value
        super.put(name, mapped)
        return this
    }

    override fun putOpt(name: String?, value: Any?): JSONObjecu {
        val mapped = if (value is JSONObject && value !is JSONObjecu) JSONObjecu(value) else value
        super.putOpt(name, mapped)
        return this
    }

    override fun optJSONObject(name: String): JSONObjecu? {
        val raw = super.optJSONObject(name) ?: return null
        return raw as? JSONObjecu ?: JSONObjecu(raw)
    }

    override fun getJSONObject(name: String): JSONObjecu {
        val raw = super.getJSONObject(name)
        return raw as? JSONObjecu ?: JSONObjecu(raw)
    }

    companion object {
        fun wrap(source: JSONObject?): JSONObjecu? = when (source) {
            null -> null
            is JSONObjecu -> source
            else -> JSONObjecu(source)
        }
    }
}
