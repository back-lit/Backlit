package app.backlit.ui

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/** Android also turns animations off to save the battery. */
internal fun moving() = ValueAnimator.areAnimatorsEnabled()

/** Whether the phone's battery saver is on. Pictures stand still for as long as it is. */
@Composable
internal fun rememberSaving(): Boolean {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var saving by remember { mutableStateOf(power.isPowerSaveMode) }
    DisposableEffect(context) {
        val heard = object : BroadcastReceiver() { override fun onReceive(context: Context, intent: Intent) { saving = power.isPowerSaveMode } }
        ContextCompat.registerReceiver(context, heard, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        saving = power.isPowerSaveMode
        onDispose { context.unregisterReceiver(heard) }
    }
    return saving
}
