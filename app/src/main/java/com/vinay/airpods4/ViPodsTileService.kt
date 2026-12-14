package com.vinay.airpods4

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class ViPodsTileService : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        val s = AirPodsMonitorService.latestState
        val tile = qsTile ?: return
        if (s == null) {
            tile.state = Tile.STATE_INACTIVE
            tile.label = "ViPods"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = "Offline"
        } else {
            tile.state = Tile.STATE_ACTIVE
            tile.label = "ViPods"
            val l = if (s.leftBattery < 0) "--" else "${s.leftBattery}%"
            val r = if (s.rightBattery < 0) "--" else "${s.rightBattery}%"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = "L:$l R:$r"
        }
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(i)
        }
    }
}
