package app.elsewhere.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.elsewhere.Prefs
import app.elsewhere.R
import app.elsewhere.mock.MockLocationService
import app.elsewhere.mock.Session
import app.elsewhere.mock.SessionState
import app.elsewhere.ui.MainActivity

/** Starts and stops at the last used position from the home screen. */
class ToggleWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, views(context, Session.state))
    }

    companion object {
        fun refresh(context: Context, state: SessionState) {
            AppWidgetManager.getInstance(context)
                ?.updateAppWidget(ComponentName(context, ToggleWidget::class.java), views(context, state))
        }

        internal fun views(context: Context, state: SessionState): RemoteViews {
            val position = state.fix?.position ?: Prefs(context).fakePosition
            return RemoteViews(context.packageName, R.layout.widget_toggle).apply {
                setTextViewText(
                    R.id.widget_status,
                    context.getString(if (state.running) R.string.status_on else R.string.status_off),
                )
                setTextViewText(
                    R.id.widget_position, position?.toString() ?: context.getString(R.string.widget_no_position),
                )
                setImageViewResource(
                    R.id.widget_toggle, if (state.running) R.drawable.ic_stop else R.drawable.ic_play,
                )
                setInt(
                    R.id.widget_toggle, "setBackgroundResource",
                    if (state.running) R.drawable.bg_round_stop else R.drawable.bg_round_start,
                )
                setContentDescription(
                    R.id.widget_toggle, context.getString(if (state.running) R.string.stop else R.string.start),
                )
                val open = PendingIntent.getActivity(
                    context, 10, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
                )
                setOnClickPendingIntent(R.id.widget_text, open)
                setOnClickPendingIntent(
                    R.id.widget_toggle,
                    // With no position to start from, the map is the place to choose one.
                    if (position == null) open else PendingIntent.getForegroundService(
                        context, 11,
                        MockLocationService.intent(context, MockLocationService.ACTION_TOGGLE),
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                )
            }
        }
    }
}
