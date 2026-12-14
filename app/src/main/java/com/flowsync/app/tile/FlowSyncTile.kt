package com.flowsync.app.tile

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.flowsync.app.R
import com.flowsync.app.data.SettingsStore

/** Quick Settings tile: one tap to pause or resume all forwarding. */
class FlowSyncTile : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refresh()
    }

    override fun onClick() {
        super.onClick()
        val settings = SettingsStore.get(this)
        settings.enabled = !settings.enabled
        refresh()
    }

    private fun refresh() {
        val tile = qsTile ?: return
        val on = SettingsStore.get(this).enabled
        tile.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.app_name)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(if (on) R.string.tile_on else R.string.tile_off)
        }
        tile.updateTile()
    }
}
