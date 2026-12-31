package app.elsewhere.ui

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ListView
import android.widget.PopupMenu
import android.widget.TextView
import app.elsewhere.R
import app.elsewhere.geo.LatLng
import app.elsewhere.places.Place
import app.elsewhere.places.PlaceStore

/** The list of saved places, with import and export. */
class PlacesDialog(
    private val activity: Activity,
    private val store: PlaceStore,
    private val current: () -> LatLng,
    private val onPick: (Place) -> Unit,
    private val onImport: () -> Unit,
    private val onExport: () -> Unit,
) {

    private val items = Adapter()

    fun show() {
        val content = activity.layoutInflater.inflate(R.layout.places, null)
        val list = content.findViewById<ListView>(R.id.places_list)
        list.emptyView = content.findViewById(R.id.places_empty)
        list.adapter = items
        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.places)
            .setView(content)
            .setPositiveButton(R.string.close, null)
            .create()
        list.setOnItemClickListener { _, _, index, _ ->
            dialog.dismiss()
            onPick(items.getItem(index))
        }
        content.findViewById<View>(R.id.places_save).setOnClickListener {
            val position = current()
            askForName("") { name ->
                store.add(Place(name.ifEmpty { position.toString() }, position))
                items.reload()
            }
        }
        content.findViewById<View>(R.id.places_import).setOnClickListener {
            dialog.dismiss()
            onImport()
        }
        content.findViewById<View>(R.id.places_export).setOnClickListener {
            dialog.dismiss()
            onExport()
        }
        dialog.show()
    }

    private fun askForName(before: String, onName: (String) -> Unit) {
        val field = activity.layoutInflater.inflate(R.layout.text_field, null)
        val input = field.findViewById<EditText>(R.id.input)
        input.setHint(R.string.place_name)
        input.setText(before)
        AlertDialog.Builder(activity)
            .setTitle(R.string.place_name)
            .setView(field)
            .setPositiveButton(R.string.save) { _, _ -> onName(input.text.toString().trim()) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showActions(anchor: View, place: Place) {
        PopupMenu(activity, anchor).apply {
            menu.add(R.string.rename).setOnMenuItemClickListener {
                askForName(place.name) { name ->
                    if (name.isNotEmpty()) store.rename(place, name)
                    items.reload()
                }
                true
            }
            menu.add(R.string.delete).setOnMenuItemClickListener {
                store.remove(place)
                items.reload()
                true
            }
        }.show()
    }

    private inner class Adapter : BaseAdapter() {
        private var places = store.all()

        fun reload() {
            places = store.all()
            notifyDataSetChanged()
        }

        override fun getCount() = places.size
        override fun getItem(index: Int) = places[index]
        override fun getItemId(index: Int) = index.toLong()

        override fun getView(index: Int, recycled: View?, parent: ViewGroup): View {
            val row = recycled ?: activity.layoutInflater.inflate(R.layout.place_row, parent, false)
            val place = places[index]
            row.findViewById<TextView>(R.id.place_name).text = place.name
            row.findViewById<TextView>(R.id.place_position).text = place.position.toString()
            row.findViewById<View>(R.id.place_more).setOnClickListener { showActions(it, place) }
            return row
        }
    }
}
