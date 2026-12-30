package app.backlit

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import app.backlit.ui.BacklitTheme
import app.backlit.ui.SheetFrame
import app.backlit.ui.WidgetForm
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Asks which game a widget on the home screen shows. */
class WidgetActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val graph = application as BacklitApp
        val widget = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val manager = AppWidgetManager.getInstance(this)
        // Any app can open this page, so it only listens for widgets that are ours.
        if (HomeWidget.CHOOSING.none { widget in manager.getAppWidgetIds(ComponentName(this, it)) }) return finish()
        // Leaving without an answer keeps the widget, on the game it shows now.
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget))
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        setContent {
            val state by remember { combine(graph.library.entries, graph.settings.values, ::Pair) }.collectAsStateWithLifecycle(null)
            state?.let { (entries, saved) ->
                BacklitTheme(saved.theme, saved.light.hues, saved.spark) {
                    SheetFrame(::finish) { leave ->
                        WidgetForm(graph.covers, entries, saved.widgets[widget]) { id ->
                            lifecycleScope.launch { graph.settings.setWidget(widget, id); HomeWidget.refresh(graph); leave() }
                        }
                    }
                }
            }
        }
    }
}
