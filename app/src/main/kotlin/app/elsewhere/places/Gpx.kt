package app.elsewhere.places

import android.util.Xml
import app.elsewhere.geo.LatLng
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Import and export as GPX waypoints, the format most map apps and GPS tools read. */
object Gpx {

    private const val NAMESPACE = "http://www.topografix.com/GPX/1/1"

    fun write(places: List<Place>, out: OutputStream) {
        val xml = Xml.newSerializer()
        xml.setOutput(out, "UTF-8")
        xml.startDocument("UTF-8", true)
        xml.setPrefix("", NAMESPACE)
        xml.startTag(NAMESPACE, "gpx")
        xml.attribute(null, "version", "1.1")
        xml.attribute(null, "creator", "Elsewhere")
        for (place in places) {
            xml.startTag(NAMESPACE, "wpt")
            xml.attribute(null, "lat", place.position.lat.toBigDecimal().toPlainString())
            xml.attribute(null, "lon", place.position.lng.toBigDecimal().toPlainString())
            xml.startTag(NAMESPACE, "name")
            xml.text(printable(place.name))
            xml.endTag(NAMESPACE, "name")
            xml.endTag(NAMESPACE, "wpt")
        }
        xml.endTag(NAMESPACE, "gpx")
        xml.endDocument()
        xml.flush()
    }

    /** @throws IOException when the file is not readable GPX. */
    fun read(input: InputStream): List<Place> {
        val places = mutableListOf<Place>()
        var position: LatLng? = null
        var name: String? = null
        var sawRoot = false
        try {
            val xml = Xml.newPullParser()
            xml.setInput(input, null)
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                when (xml.eventType) {
                    XmlPullParser.START_TAG -> when (xml.name) {
                        "gpx" -> sawRoot = true
                        "wpt" -> {
                            val lat = xml.getAttributeValue(null, "lat")?.toDoubleOrNull()
                            val lon = xml.getAttributeValue(null, "lon")?.toDoubleOrNull()
                            position = if (lat != null && lon != null) LatLng.of(lat, lon) else null
                            name = null
                        }
                        // Depth 3 is gpx > wpt > name, so a name inside an extension is ignored.
                        "name" -> if (position != null && xml.depth == 3) name = xml.nextText().trim()
                    }
                    XmlPullParser.END_TAG -> if (xml.name == "wpt") {
                        position?.let { places += Place(name?.ifEmpty { null } ?: it.toString(), it) }
                        position = null
                    }
                }
            }
        } catch (e: XmlPullParserException) {
            throw IOException("Not a GPX file", e)
        }
        if (!sawRoot) throw IOException("Not a GPX file")
        return places
    }

    /** XML has no way to write control characters, not even escaped. */
    private fun printable(text: String) = text.filter { it >= ' ' }
}
