package com.screendd

import android.content.ComponentName
import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast

/**
 * 控制中心磁贴：点一下在「最大锁屏时长（10 分钟）」和「上次的锁屏时长」之间切换。
 *
 * 注意：磁贴由 SystemUI 按需绑定，应用进程平时可以是死的，不需要常驻后台。
 *
 * 状态显示的三重保障（长时间待机后磁贴熄灭的根因是「显示」而非「系统值」）：
 * 1. 每次 onStartListening（下拉控制中心）都重新读系统真值刷新；
 * 2. 监听 SCREEN_OFF_TIMEOUT 变化，值一变立刻同步磁贴，不依赖下次下拉；
 * 3. 读不到设置项时用上次已知状态兜底，绝不因为一次读取失败就显示成「关」。
 */
class ScreenTimeoutTileService : TileService() {

    private var observer: ContentObserver? = null
    private var retryScheduled = false

    override fun onStartListening() {
        super.onStartListening()
        registerObserver()
        refreshTile()
    }

    override fun onStopListening() {
        unregisterObserver()
        super.onStopListening()
    }

    override fun onTileAdded() {
        super.onTileAdded()
        // 刚被添加到控制中心时，主动请求一次监听，避免首帧状态是默认的「关」
        requestListeningState(applicationContext, ComponentName(this, ScreenTimeoutTileService::class.java))
    }

    private fun registerObserver() {
        if (observer != null) return
        val o = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                refreshTile()
            }
        }
        observer = o
        try {
            contentResolver.registerContentObserver(
                Settings.System.getUriFor(Settings.System.SCREEN_OFF_TIMEOUT),
                false,
                o
            )
        } catch (_: Exception) {
            observer = null
        }
    }

    private fun unregisterObserver() {
        observer?.let {
            try {
                contentResolver.unregisterContentObserver(it)
            } catch (_: Exception) {
                // 忽略：进程可能已被回收
            }
        }
        observer = null
    }

    override fun onClick() {
        super.onClick()
        val ctx = applicationContext
        if (!TimeoutRepository.canWrite(ctx)) {
            toast("请先打开 screendd 授予「修改系统设置」权限")
            return
        }
        if (isLocked) {
            unlockAndRun { toggle() }
        } else {
            toggle()
        }
    }

    private fun toggle() {
        val ctx = applicationContext
        if (TimeoutRepository.isAtMax(ctx)) {
            val ok = TimeoutRepository.disable(ctx)
            if (ok) {
                toast("已恢复上次锁屏时长（${TimeoutRepository.formatMs(TimeoutRepository.savedTimeout(ctx))}）")
            } else {
                toast("恢复失败，请检查权限")
            }
        } else {
            val ok = TimeoutRepository.enable(ctx)
            if (ok) {
                toast("已设置到最大锁屏时长")
            } else {
                toast("设置失败，请检查权限")
            }
        }
        refreshTile()
        // 系统写入与 SystemUI 回读之间可能有极短延迟，稍后再刷一次，防止磁贴停在旧状态
        Handler(Looper.getMainLooper()).postDelayed({ refreshTile() }, 300)
    }

    private fun refreshTile() {
        val ctx = applicationContext
        val tile = qsTile
        if (tile == null) {
            // 极少数情况下服务已连上但 qsTile 还没就绪，稍后重试一次，
            // 否则磁贴会停在默认的「关」状态。
            if (!retryScheduled) {
                retryScheduled = true
                Handler(Looper.getMainLooper()).postDelayed({
                    retryScheduled = false
                    refreshTile()
                }, 500)
            }
            return
        }
        val atMax = TimeoutRepository.isAtMax(ctx)
        tile.state = if (atMax) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        // 副标题直接显示当前系统值，作为 Toast 被 ROM 屏蔽时的兜底反馈
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = "当前自动锁屏时长：${TimeoutRepository.formatMs(TimeoutRepository.currentTimeout(ctx))}"
        }
        tile.updateTile()
    }

    private fun toast(msg: String) {
        Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
    }
}
