package com.screendd

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings

/**
 * 读写系统自动锁屏时长（Settings.System.SCREEN_OFF_TIMEOUT）。
 *
 * 设计要点：
 * - 开启时把「当前值」存进 SharedPreferences，再写入最大值；
 * - 关闭时只有「当前值仍是最大值」才写回保存值，避免覆盖用户手动改的值；
 * - 磁贴/界面状态一律以系统真实值为准，但读取失败时用上次已知状态兜底，
 *   避免 SettingsProvider 暂时读不到（开机中、长待机后、SystemUI 重启）时把状态误判为「关」。
 */
object TimeoutRepository {

    /** OriginOS 6 的最大自动锁屏时长：10 分钟 */
    const val MAX_TIMEOUT_MS = 600_000

    /** 日常兜底值：1 分钟（保存值丢失时用它） */
    const val DEFAULT_TIMEOUT_MS = 60_000

    private const val PREFS = "screendd_prefs"
    private const val KEY_SAVED = "saved_timeout"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LAST_AT_MAX = "last_at_max"

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun canWrite(ctx: Context): Boolean = Settings.System.canWrite(ctx)

    /**
     * 读系统值；读不到（键不存在 / 值不是数字）时返回 null。
     *
     * 注意：不要用 getInt 的默认值，因为默认值和真实值无法区分——
     * 开机早期或 SystemUI 刚重启时设置项可能暂时读不到，
     * 那样会被误判成「1 分钟」，磁贴就显示成熄灭了。
     */
    fun readTimeoutOrNull(ctx: Context): Int? = try {
        Settings.System.getString(ctx.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT)
            ?.trim()
            ?.toIntOrNull()
    } catch (_: Exception) {
        null
    }

    fun currentTimeout(ctx: Context): Int = readTimeoutOrNull(ctx) ?: DEFAULT_TIMEOUT_MS

    /**
     * 是否处于「最大锁屏时长」状态。
     *
     * 读到真实值时以真实值为准并记下；读不到时用上次记下的状态兜底，
     * 这样短暂读不到设置项不会让磁贴状态翻转。
     */
    fun isAtMax(ctx: Context): Boolean {
        val v = readTimeoutOrNull(ctx)
        if (v != null) {
            val atMax = v == MAX_TIMEOUT_MS
            val p = prefs(ctx)
            if (p.getBoolean(KEY_LAST_AT_MAX, false) != atMax) {
                p.edit().putBoolean(KEY_LAST_AT_MAX, atMax).apply()
            }
            return atMax
        }
        return prefs(ctx).getBoolean(KEY_LAST_AT_MAX, false)
    }

    fun savedTimeout(ctx: Context): Int =
        prefs(ctx).getInt(KEY_SAVED, DEFAULT_TIMEOUT_MS)

    fun isEnabledFlag(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_ENABLED, false)

    /** 开启：保存当前值 → 写入最大值。返回是否成功。 */
    fun enable(ctx: Context): Boolean {
        if (!canWrite(ctx)) return false
        val cur = currentTimeout(ctx)
        // 当前已经是最大值时不覆盖保存值，否则关闭会「恢复」成最大值，等于关不掉
        val toSave = if (cur == MAX_TIMEOUT_MS) savedTimeout(ctx) else cur
        prefs(ctx).edit()
            .putInt(KEY_SAVED, toSave)
            .putBoolean(KEY_ENABLED, true)
            .apply()
        val ok = Settings.System.putInt(
            ctx.contentResolver,
            Settings.System.SCREEN_OFF_TIMEOUT,
            MAX_TIMEOUT_MS
        )
        if (ok) prefs(ctx).edit().putBoolean(KEY_LAST_AT_MAX, true).apply()
        return ok
    }

    /** 关闭：若当前仍是最大值，写回保存值；否则只把标记置为关闭。 */
    fun disable(ctx: Context): Boolean {
        if (!canWrite(ctx)) return false
        val ok = if (isAtMax(ctx)) {
            Settings.System.putInt(
                ctx.contentResolver,
                Settings.System.SCREEN_OFF_TIMEOUT,
                savedTimeout(ctx)
            )
        } else {
            true
        }
        prefs(ctx).edit()
            .putBoolean(KEY_ENABLED, false)
            .putBoolean(KEY_LAST_AT_MAX, false)
            .apply()
        return ok
    }

    /** 兜底：直接恢复日常值（1 分钟）。 */
    fun restoreDefault(ctx: Context): Boolean {
        if (!canWrite(ctx)) return false
        val ok = Settings.System.putInt(
            ctx.contentResolver,
            Settings.System.SCREEN_OFF_TIMEOUT,
            DEFAULT_TIMEOUT_MS
        )
        prefs(ctx).edit()
            .putBoolean(KEY_ENABLED, false)
            .putBoolean(KEY_LAST_AT_MAX, false)
            .apply()
        return ok
    }

    fun formatMs(ms: Int): String = when {
        ms >= 60_000 && ms % 60_000 == 0 -> "${ms / 60_000} 分钟"
        ms >= 1_000 && ms % 1_000 == 0 -> "${ms / 1_000} 秒"
        else -> "${ms} 毫秒"
    }
}
