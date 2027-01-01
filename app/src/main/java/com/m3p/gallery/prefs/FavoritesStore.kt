package com.m3p.gallery.prefs

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri

object FavoritesStore {
    private const val PREFS_NAME = "m3p_favorites"
    private const val KEY_URIS = "fav_uris"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadAll(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_URIS, emptySet())?.toSet() ?: emptySet()

    fun isFavorite(context: Context, uri: Uri): Boolean =
        loadAll(context).contains(uri.toString())

    fun toggle(context: Context, uri: Uri): Boolean {
        val next = loadAll(context).toMutableSet()
        val key = uri.toString()
        val added = if (next.contains(key)) {
            next.remove(key)
            false
        } else {
            next.add(key)
            true
        }
        prefs(context).edit().putStringSet(KEY_URIS, next).apply()
        return added
    }

    fun addAll(context: Context, uris: Collection<Uri>) {
        val next = loadAll(context).toMutableSet()
        uris.forEach { next.add(it.toString()) }
        prefs(context).edit().putStringSet(KEY_URIS, next).apply()
    }

    fun removeAll(context: Context, uris: Collection<Uri>) {
        val next = loadAll(context).toMutableSet()
        uris.forEach { next.remove(it.toString()) }
        prefs(context).edit().putStringSet(KEY_URIS, next).apply()
    }
}
