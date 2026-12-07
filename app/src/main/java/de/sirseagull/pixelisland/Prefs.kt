package de.sirseagull.pixelisland

import android.content.Context

object Prefs {
    private fun sp(ctx: Context) = ctx.getSharedPreferences("island", Context.MODE_PRIVATE)
    fun offset(ctx: Context): Float = sp(ctx).getFloat("offset", 0f)
    fun setOffset(ctx: Context, v: Float) = sp(ctx).edit().putFloat("offset", v).apply()
}
