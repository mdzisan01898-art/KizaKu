// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.domain.repository

/** PERF: the provider used last is loaded before all other plugins, so Home fills quickly. */
object PluginLoadPriority {
    @Volatile
    var preferredProviderId: String? = null
}
