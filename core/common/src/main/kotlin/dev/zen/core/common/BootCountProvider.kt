package dev.zen.core.common

import android.content.Context
import android.provider.Settings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** `Settings.Global.BOOT_COUNT`: `elapsedRealtime` values saved before a reboot are meaningless. */
fun interface BootCountProvider {
    fun bootCount(): Int
}

class SystemBootCountProvider
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
) : BootCountProvider {
    override fun bootCount(): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
}
