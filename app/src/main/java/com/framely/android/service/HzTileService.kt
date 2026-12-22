package com.framely.android.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.framely.android.core.HzOrchestrator
import com.framely.android.core.HzPrefsStore
import com.framely.android.core.RateTier

class HzTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        HzPrefsStore.init(applicationContext)
        HzOrchestrator.reconcilePowerSave(applicationContext)
        renderTile()
    }

    override fun onClick() {
        super.onClick()
        HzOrchestrator.cycleFromTile(applicationContext)
        renderTile()
    }

    private fun renderTile() {
        val tile = qsTile ?: return
        val state = HzPrefsStore.state.value
        val activeRate = state.effectiveTargetRate
        tile.label = if (activeRate == RateTier.AUTO) "帧律" else "锁 ${activeRate.shortLabel}"
        tile.subtitle = when {
            state.pausedByPowerSave -> "省电已暂停 · 点击切换"
            activeRate == RateTier.AUTO -> "自动调节"
            else -> "${state.strategy.title} · 点击切换"
        }
        tile.state = if (activeRate == RateTier.AUTO || state.pausedByPowerSave) {
            Tile.STATE_INACTIVE
        } else {
            Tile.STATE_ACTIVE
        }
        tile.updateTile()
    }
}
