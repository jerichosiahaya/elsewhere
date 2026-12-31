package app.elsewhere.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import app.elsewhere.Prefs
import app.elsewhere.R
import app.elsewhere.geo.LatLng
import app.elsewhere.mock.MockLocationService
import app.elsewhere.mock.MockProviders
import app.elsewhere.mock.Notifications
import app.elsewhere.mock.Session
import app.elsewhere.mock.SessionState
import app.elsewhere.mock.SessionState.Problem
import app.elsewhere.places.Gpx
import app.elsewhere.places.PlaceStore
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import java.io.IOException
import kotlin.math.hypot

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private lateinit var places: PlaceStore
    private lateinit var map: MapView
    private lateinit var marker: FakeMarker
    private lateinit var pin: View
    private lateinit var status: TextView
    private lateinit var coordinates: TextView
    private lateinit var toggle: ImageButton
    private lateinit var joystick: ImageButton
    private lateinit var moveHere: View

    private var state = SessionState()

    /** While running: the map keeps the fake position in the middle until the user drags it away. */
    private var following = true
    private var findingMe: CancellationSignal? = null

    private val onState: (SessionState) -> Unit = ::render

    /** The map only knows its center to the nearest pixel, so a spot that was set exactly is kept here. */
    private var exactTarget: LatLng? = null

    /** The point under the pin. */
    private val target: LatLng
        get() = exactTarget ?: map.mapCenter.let { LatLng(it.latitude.coerceIn(-90.0, 90.0), LatLng.wrapLng(it.longitude)) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        places = PlaceStore(prefs)
        setContentView(R.layout.main)
        pin = findViewById(R.id.pin)
        status = findViewById(R.id.status)
        coordinates = findViewById(R.id.coordinates)
        toggle = findViewById(R.id.toggle)
        joystick = findViewById(R.id.joystick)
        moveHere = findViewById(R.id.move_here)
        keepClearOfSystemBars()
        setUpMap()

        toggle.setOnClickListener { if (state.running) send(MockLocationService.ACTION_STOP) else startHere() }
        moveHere.setOnClickListener { startHere() }
        joystick.setOnClickListener { toggleJoystick() }
        coordinates.setOnClickListener { askForCoordinates() }
        findViewById<View>(R.id.zoom_in).setOnClickListener { map.controller.zoomIn() }
        findViewById<View>(R.id.zoom_out).setOnClickListener { map.controller.zoomOut() }
        findViewById<View>(R.id.my_location).setOnClickListener { goToMyLocation() }
        findViewById<View>(R.id.places).setOnClickListener { showPlaces() }
        findViewById<View>(R.id.settings).setOnClickListener { SettingsDialog(this, prefs).show() }
        findViewById<View>(R.id.attribution).setOnClickListener {
            open(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.openstreetmap.org/copyright")))
        }
        // Reopened while running: start on the fake position. Rotated: keep what was being looked at.
        following = savedInstanceState?.getBoolean(KEY_FOLLOWING) ?: true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_FOLLOWING, following)
    }

    override fun onStart() {
        super.onStart()
        map.onResume()
        Session.observe(onState)
    }

    override fun onStop() {
        Session.stopObserving(onState)
        findingMe?.cancel()
        prefs.mapCenter = target
        prefs.mapZoom = map.zoomLevelDouble
        map.onPause()
        super.onStop()
    }

    override fun onDestroy() {
        map.onDetach()
        super.onDestroy()
    }

    // region Map

    @SuppressLint("ClickableViewAccessibility")
    private fun setUpMap() {
        map = findViewById(R.id.map)
        map.setTileSource(TileSourceFactory.MAPNIK)
        map.setMultiTouchControls(true)
        map.isTilesScaledToDpi = true
        map.minZoomLevel = 3.0
        map.maxZoomLevel = 20.0
        map.isVerticalMapRepetitionEnabled = false
        map.setScrollableAreaLimitLatitude(85.05, -85.05, 0)
        map.zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        map.controller.setZoom(prefs.mapZoom)
        center(prefs.mapCenter ?: prefs.fakePosition ?: FIRST_VIEW)

        marker = FakeMarker(this, map)
        marker.onMoved = { if (following) center(it) }
        map.overlays.add(marker)

        map.addMapListener(object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean {
                showCoordinates()
                return false
            }

            override fun onZoom(event: ZoomEvent?) = false
        })

        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        map.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                }
                MotionEvent.ACTION_MOVE ->
                    if (hypot(event.x - downX, event.y - downY) > slop) {
                        exactTarget = null
                        if (following) follow(false)
                    }
            }
            false
        }
    }

    private fun center(position: LatLng) {
        exactTarget = position
        map.controller.setCenter(GeoPoint(position.lat, position.lng))
    }

    /** Shows a spot without moving the fake position there. */
    private fun lookAt(position: LatLng) {
        follow(false)
        if (map.zoomLevelDouble < 14) map.controller.setZoom(16.0)
        center(position)
    }

    private fun follow(on: Boolean) {
        following = on
        if (on) marker.position?.let(::center)
        showControls()
    }

    // endregion

    // region State on screen

    private fun render(next: SessionState) {
        if (next.running && !state.running && findingMe != null) findingMe?.cancel()
        state = next
        marker.show(next.fix)
        showControls()
        next.problem?.let {
            Session.problemSeen()
            explain(it)
        }
    }

    private fun showControls() {
        val running = state.running
        val choosing = !running || !following
        pin.visibility = if (choosing) View.VISIBLE else View.INVISIBLE
        moveHere.visibility = if (running && choosing) View.VISIBLE else View.GONE
        status.setText(
            when {
                !running -> R.string.hint_choose
                choosing -> R.string.hint_move
                else -> R.string.hint_running
            }
        )
        toggle.setImageResource(if (running) R.drawable.ic_stop else R.drawable.ic_play)
        toggle.setBackgroundResource(if (running) R.drawable.bg_round_stop else R.drawable.bg_round_start)
        toggle.contentDescription = getString(if (running) R.string.stop else R.string.start)
        joystick.visibility = if (running) View.VISIBLE else View.GONE
        joystick.isSelected = state.joystickShown
        joystick.contentDescription =
            getString(if (state.joystickShown) R.string.hide_joystick else R.string.show_joystick)
        showCoordinates()
    }

    private fun showCoordinates() {
        val fake = marker.position
        coordinates.text = (if (state.running && following && fake != null) fake else target).toString()
    }

    private fun explain(problem: Problem) {
        if (problem == Problem.NOT_MOCK_APP) explainSetup()
        else toast(Notifications.textFor(problem))
    }

    private fun keepClearOfSystemBars() {
        val controls = findViewById<View>(R.id.controls)
        controls.setOnApplyWindowInsetsListener { view, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
    }

    // endregion

    // region Starting and stopping

    private fun startHere() {
        if (!MockProviders(this).isAllowed()) {
            explainSetup()
            return
        }
        if (!getSystemService(LocationManager::class.java).isLocationEnabled) {
            // The simulated location is still sent, but Android passes nothing on to other apps.
            toast(R.string.location_off)
        }
        askForNotificationsOnce()
        val chosen = target
        following = true
        startForegroundService(MockLocationService.startIntent(this, chosen))
    }

    private fun send(action: String) {
        startForegroundService(MockLocationService.intent(this, action))
    }

    /** Without it everything still works, but the Stop button in the notification stays hidden. */
    private fun askForNotificationsOnce() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
    }

    private fun toggleJoystick() {
        if (Settings.canDrawOverlays(this)) {
            send(MockLocationService.ACTION_JOYSTICK)
            follow(true)
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.overlay_title)
            .setMessage(R.string.overlay_message)
            .setPositiveButton(R.string.open_settings) { _, _ ->
                open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun explainSetup() {
        val developer = Settings.Global.getInt(
            contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0,
        ) != 0
        AlertDialog.Builder(this)
            .setTitle(R.string.setup_title)
            .setMessage(if (developer) R.string.setup_pick_app else R.string.setup_developer_options)
            .setPositiveButton(R.string.open_settings) { _, _ ->
                open(
                    Intent(
                        if (developer) Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS
                        else Settings.ACTION_DEVICE_INFO_SETTINGS
                    )
                )
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    // endregion

    // region My location

    private fun goToMyLocation() {
        if (state.running) {
            // The real location is hidden from this app too, so "me" is the fake position.
            follow(true)
            return
        }
        val granted = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (granted) findMe()
        else requestPermissions(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            REQUEST_LOCATION,
        )
    }

    @SuppressLint("MissingPermission")
    private fun findMe() {
        val manager = getSystemService(LocationManager::class.java)
        val fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val provider = listOfNotNull(
            "fused",
            LocationManager.NETWORK_PROVIDER,
            LocationManager.GPS_PROVIDER.takeIf { fine },
        ).firstOrNull { it in manager.allProviders && manager.isProviderEnabled(it) }
        if (provider == null) {
            toast(R.string.location_off)
            return
        }
        toast(R.string.finding_you)
        findingMe?.cancel()
        val signal = CancellationSignal()
        findingMe = signal
        manager.getCurrentLocation(provider, signal, mainExecutor) { location ->
            if (signal.isCanceled) return@getCurrentLocation
            findingMe = null
            if (location == null) toast(R.string.location_not_found)
            else lookAt(LatLng(location.latitude, location.longitude))
        }
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (code != REQUEST_LOCATION || results.isEmpty()) return
        if (results.any { it == PackageManager.PERMISSION_GRANTED }) findMe()
        else toast(R.string.location_denied)
    }

    // endregion

    // region Coordinates and places

    private fun askForCoordinates() {
        val field = layoutInflater.inflate(R.layout.text_field, null)
        val input = field.findViewById<EditText>(R.id.input)
        input.setHint(R.string.coordinates_hint)
        input.setText(coordinates.text)
        input.selectAll()
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.go_to_coordinates)
            .setView(field)
            .setPositiveButton(R.string.go, null)
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        // Set here and not in the builder, so a typo keeps the dialog open.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val position = LatLng.parse(input.text.toString())
            if (position == null) {
                input.error = getString(R.string.coordinates_wrong)
            } else {
                dialog.dismiss()
                lookAt(position)
            }
        }
    }

    private fun showPlaces() {
        PlacesDialog(
            this, places,
            current = { marker.position.takeIf { state.running && following } ?: target },
            onPick = { lookAt(it.position) },
            onImport = {
                open(
                    // GPX has no agreed file type, so filtering would hide valid files.
                    Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"),
                    REQUEST_IMPORT,
                )
            },
            onExport = {
                open(
                    Intent(Intent.ACTION_CREATE_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("application/gpx+xml")
                        .putExtra(Intent.EXTRA_TITLE, "elsewhere-places.gpx"),
                    REQUEST_EXPORT,
                )
            },
        ).show()
    }

    @Deprecated("The replacement needs AndroidX, which this app does without.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val file = data?.data
        if (resultCode != RESULT_OK || file == null) return
        when (requestCode) {
            REQUEST_IMPORT -> importPlaces(file)
            REQUEST_EXPORT -> exportPlaces(file)
        }
    }

    private fun importPlaces(file: Uri) {
        try {
            val found = contentResolver.openInputStream(file)?.use(Gpx::read) ?: throw IOException("No content")
            val added = places.merge(found)
            toast(resources.getQuantityString(R.plurals.imported, added, added))
        } catch (_: IOException) {
            toast(R.string.import_failed)
        } catch (_: SecurityException) {
            toast(R.string.import_failed)
        }
    }

    private fun exportPlaces(file: Uri) {
        try {
            val all = places.all()
            // "wt" empties an existing file first, or the end of a longer one would stay behind.
            contentResolver.openOutputStream(file, "wt")?.use { Gpx.write(all, it) } ?: throw IOException("No access")
            toast(resources.getQuantityString(R.plurals.exported, all.size, all.size))
        } catch (_: IOException) {
            toast(R.string.export_failed)
        } catch (_: SecurityException) {
            toast(R.string.export_failed)
        }
    }

    // endregion

    private fun open(intent: Intent, requestCode: Int? = null) {
        try {
            @Suppress("DEPRECATION")
            if (requestCode == null) startActivity(intent) else startActivityForResult(intent, requestCode)
        } catch (_: ActivityNotFoundException) {
            toast(R.string.cannot_open)
        }
    }

    private fun toast(text: Int) = toast(getString(text))

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_LONG).show()

    private companion object {
        const val KEY_FOLLOWING = "following"
        const val REQUEST_NOTIFICATIONS = 1
        const val REQUEST_LOCATION = 2
        const val REQUEST_IMPORT = 3
        const val REQUEST_EXPORT = 4

        /** The National Monument in Jakarta. Only seen on the very first start. */
        val FIRST_VIEW = LatLng(-6.175392, 106.827153)
    }
}
