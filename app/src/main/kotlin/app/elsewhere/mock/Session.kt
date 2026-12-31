package app.elsewhere.mock

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArraySet

/** What the service is doing right now, for the screen and the widget to follow. */
data class SessionState(
    val fix: Fix? = null,
    val joystickShown: Boolean = false,
    val problem: Problem? = null,
) {
    val running get() = fix != null

    enum class Problem { NOT_MOCK_APP, NOT_ALLOWED_TO_START, UNSUPPORTED }
}

object Session {

    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<(SessionState) -> Unit>()

    @Volatile
    var state = SessionState()
        private set

    /** [listener] is called on the main thread, right away and after every change. */
    fun observe(listener: (SessionState) -> Unit) {
        listeners += listener
        listener(state)
    }

    fun stopObserving(listener: (SessionState) -> Unit) {
        listeners -= listener
    }

    /** Call after telling the user, so the same problem is not brought up again. */
    fun problemSeen() {
        if (state.problem != null) publish(state.copy(problem = null))
    }

    internal fun publish(next: SessionState) {
        state = next
        main.post { listeners.forEach { it(state) } }
    }
}
