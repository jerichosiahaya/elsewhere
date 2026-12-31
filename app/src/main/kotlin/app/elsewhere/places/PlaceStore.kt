package app.elsewhere.places

import app.elsewhere.Prefs
import app.elsewhere.geo.LatLng
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Saved places, newest first. */
class PlaceStore(private val prefs: Prefs) {

    fun all(): List<Place> {
        val json = prefs.placesJson ?: return emptyList()
        return try {
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { i ->
                val item = array.getJSONObject(i)
                LatLng.of(item.getDouble("lat"), item.getDouble("lng"))
                    ?.let { Place(item.getString("name"), it) }
            }
        } catch (_: JSONException) {
            emptyList()
        }
    }

    fun add(place: Place) = save(listOf(place) + all())

    fun remove(place: Place) = save(all() - place)

    fun rename(place: Place, name: String) =
        save(all().map { if (it == place) it.copy(name = name) else it })

    /** Adds what is not there yet and returns how many that were. */
    fun merge(incoming: List<Place>): Int {
        val current = all()
        val fresh = incoming.distinct() - current.toSet()
        save(current + fresh)
        return fresh.size
    }

    private fun save(places: List<Place>) {
        val array = JSONArray()
        places.forEach {
            array.put(
                JSONObject()
                    .put("name", it.name)
                    .put("lat", it.position.lat)
                    .put("lng", it.position.lng)
            )
        }
        prefs.placesJson = array.toString()
    }
}
