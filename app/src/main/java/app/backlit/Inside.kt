package app.backlit

import android.content.Context
import android.content.Intent
import java.security.SecureRandom

/**
 * Marks what widgets, shortcuts and notifications of Backlit ask the app to do. The app has to be open to others, as the home screen starts it,
 * so without the mark any app could start a timer here. Nobody else can read it.
 */
object Inside {
    private const val MARK = "app.backlit.INSIDE"

    @Synchronized private fun mark(context: Context): String = context.getSharedPreferences("inside", Context.MODE_PRIVATE).let { kept ->
        kept.getString("mark", null) ?: ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }.also { kept.edit().putString("mark", it).commit() }
    }

    fun own(context: Context, intent: Intent): Intent = intent.putExtra(MARK, mark(context))
    fun owns(context: Context, intent: Intent) = intent.getStringExtra(MARK) == mark(context)
}
