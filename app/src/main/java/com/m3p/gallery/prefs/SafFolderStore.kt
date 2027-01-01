package com.m3p.gallery.prefs

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri

object SafFolderStore {
    private const val PREFS_NAME = "m3p_saf_folders"
    private const val KEY_TREES = "tree_uris"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadTrees(context: Context): List<Uri> =
        prefs(context).getStringSet(KEY_TREES, emptySet())
            ?.mapNotNull { runCatching { Uri.parse(it) }.getOrNull() }
            ?: emptyList()

    fun addTree(context: Context, treeUri: Uri) {
        val next = (prefs(context).getStringSet(KEY_TREES, emptySet()) ?: emptySet()).toMutableSet()
        next.add(treeUri.toString())
        prefs(context).edit().putStringSet(KEY_TREES, next).apply()
    }
}
