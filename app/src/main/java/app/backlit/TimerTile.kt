package app.backlit

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** A quick settings tile, which starts and stops the timer from the lock screen as well. */
class TimerTile : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + careful())

    override fun onStartListening() { scope.launch { draw() } }

    override fun onClick() {
        scope.launch {
            val app = application as BacklitApp
            val running = app.settings.values.first().timer?.paused == false
            TimerReceiver.act(app, if (running) TimerReceiver.STOP else TimerReceiver.START)
            draw()
        }
    }

    private suspend fun draw() {
        val app = application as BacklitApp
        val tile = qsTile ?: return
        val timer = app.settings.values.first().timer
        val game = (timer?.let { app.library.entry(it.gameId) } ?: PlayTimer.lead(app))?.game
        tile.state = if (timer != null && !timer.paused) Tile.STATE_ACTIVE else if (game == null) Tile.STATE_UNAVAILABLE else Tile.STATE_INACTIVE
        tile.icon = Icon.createWithResource(this, R.drawable.ic_timer)
        tile.label = if (timer == null) tr("Play timer") else if (timer.paused) tr("Timer paused") else tr("Timer running")
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = game?.title ?: tr("Nothing to time")
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
