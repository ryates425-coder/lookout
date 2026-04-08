package com.lookoutbelow.tetris.nakama

import android.content.Context
import java.util.UUID

private const val PREFS = "lookoutbelow_nakama"
private const val KEY_DEVICE_ID = "device_id"

fun Context.lookoutNakamaDeviceId(): String {
    val sp = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val existing = sp.getString(KEY_DEVICE_ID, null)
    if (existing != null) return existing
    val id = UUID.randomUUID().toString()
    sp.edit().putString(KEY_DEVICE_ID, id).apply()
    return id
}
