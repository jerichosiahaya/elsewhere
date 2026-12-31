package app.elsewhere

import app.elsewhere.geo.LatLng
import app.elsewhere.places.Gpx
import app.elsewhere.places.Place
import app.elsewhere.places.PlaceStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PlacesTest {

    private val monas = Place("Monas", LatLng(-6.175392, 106.827153))
    private val odd = Place("Café <&> \"東京\"", LatLng(0.0000012, -179.5))

    private fun read(text: String) = Gpx.read(text.byteInputStream())

    @Test
    fun `what is exported can be imported again`() {
        val out = ByteArrayOutputStream()
        Gpx.write(listOf(monas, odd), out)
        assertEquals(listOf(monas, odd), Gpx.read(out.toByteArray().inputStream()))
    }

    @Test
    fun `reads a file from another tool`() {
        val places = read(
            """<?xml version="1.0"?>
            <gpx version="1.1" creator="x" xmlns="http://www.topografix.com/GPX/1/1" xmlns:o="urn:o">
              <metadata><name>My trip</name></metadata>
              <wpt lat="1.5" lon="2.5"><ele>4</ele><name> Home </name><extensions><o:name>no</o:name></extensions></wpt>
              <wpt lat="3" lon="4"/>
              <wpt lat="95" lon="4"><name>Not on Earth</name></wpt>
              <trk><name>Track</name><trkseg><trkpt lat="1" lon="1"/></trkseg></trk>
            </gpx>"""
        )
        assertEquals(
            listOf(Place("Home", LatLng(1.5, 2.5)), Place("3.000000, 4.000000", LatLng(3.0, 4.0))), places,
        )
    }

    @Test
    fun `refuses files that are not GPX`() {
        for (text in listOf("", "hello", "<html></html>", "<gpx><wpt lat=")) {
            assertThrows(text, IOException::class.java) { read(text) }
        }
    }

    @Test
    fun `importing twice adds nothing the second time`() {
        val store = PlaceStore(Prefs(RuntimeEnvironment.getApplication()))
        store.add(monas)
        assertEquals(1, store.merge(listOf(monas, odd, odd)))
        assertEquals(0, store.merge(listOf(monas, odd)))
        store.rename(odd, "Tokyo")
        store.remove(monas)
        assertEquals(listOf(Place("Tokyo", odd.position)), store.all())
    }
}
