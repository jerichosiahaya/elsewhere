package app.elsewhere.ui

import android.app.Activity
import android.app.AlertDialog
import android.widget.EditText
import app.elsewhere.Prefs
import app.elsewhere.R

/** What the simulated location reports besides the position. Applies at once, also while running. */
class SettingsDialog(private val activity: Activity, private val prefs: Prefs) {

    fun show() {
        val content = activity.layoutInflater.inflate(R.layout.settings, null)
        val accuracy = content.findViewById<EditText>(R.id.accuracy)
        val altitude = content.findViewById<EditText>(R.id.altitude)
        accuracy.setText(plain(prefs.accuracyMeters.toDouble()))
        altitude.setText(plain(prefs.altitudeMeters))
        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.settings)
            .setView(content)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val newAccuracy = accuracy.text.toString().toFloatOrNull()?.takeIf { it in 1f..5000f }
            val newAltitude = altitude.text.toString().toDoubleOrNull()?.takeIf { it in -500.0..20000.0 }
            if (newAccuracy == null) accuracy.error = activity.getString(R.string.accuracy_range)
            if (newAltitude == null) altitude.error = activity.getString(R.string.altitude_range)
            if (newAccuracy != null && newAltitude != null) {
                prefs.accuracyMeters = newAccuracy
                prefs.altitudeMeters = newAltitude
                dialog.dismiss()
            }
        }
    }

    private fun plain(value: Double) =
        if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
}
