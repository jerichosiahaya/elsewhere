package app.elsewhere.mock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import app.elsewhere.R
import app.elsewhere.mock.SessionState.Problem
import app.elsewhere.ui.MainActivity

class Notifications(private val context: Context) {

    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannel(
            NotificationChannel(
                RUNNING_CHANNEL, context.getString(R.string.channel_running), NotificationManager.IMPORTANCE_LOW,
            )
        )
        manager.createNotificationChannel(
            NotificationChannel(
                PROBLEM_CHANNEL, context.getString(R.string.channel_problems), NotificationManager.IMPORTANCE_DEFAULT,
            )
        )
    }

    fun running(state: SessionState): Notification {
        val builder = Notification.Builder(context, RUNNING_CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(context.getString(R.string.notification_title))
            .setContentText(state.fix?.position?.toString())
            .setContentIntent(openApp())
            .setCategory(Notification.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(action(R.string.stop, MockLocationService.ACTION_STOP, 1))
            .addAction(
                action(
                    if (state.joystickShown) R.string.hide_joystick else R.string.show_joystick,
                    MockLocationService.ACTION_JOYSTICK, 2,
                )
            )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // Otherwise the system may hold it back for ten seconds, and the Stop button with it.
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        return builder.build()
    }

    fun update(state: SessionState) = manager.notify(RUNNING_ID, running(state))

    /** For starts from the widget, where there is no screen to show the problem on. */
    fun showProblem(problem: Problem) {
        val text = context.getString(textFor(problem))
        manager.notify(
            PROBLEM_ID,
            Notification.Builder(context, PROBLEM_CHANNEL)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(context.getString(R.string.problem_title))
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(openApp())
                .setAutoCancel(true)
                .build(),
        )
    }

    fun clearProblem() = manager.cancel(PROBLEM_ID)

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun action(label: Int, action: String, requestCode: Int): Notification.Action =
        Notification.Action.Builder(
            Icon.createWithResource(context, R.drawable.ic_stat),
            context.getString(label),
            PendingIntent.getForegroundService(
                context, requestCode, MockLocationService.intent(context, action), PendingIntent.FLAG_IMMUTABLE,
            ),
        ).build()

    companion object {
        const val RUNNING_ID = 1
        private const val PROBLEM_ID = 2
        private const val RUNNING_CHANNEL = "running"
        private const val PROBLEM_CHANNEL = "problems"

        fun textFor(problem: Problem): Int = when (problem) {
            Problem.NOT_MOCK_APP -> R.string.problem_not_mock_app
            Problem.NOT_ALLOWED_TO_START -> R.string.problem_background
            Problem.UNSUPPORTED -> R.string.problem_unsupported
        }
    }
}
