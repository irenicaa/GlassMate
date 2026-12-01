package pro.irenica.glass.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class SharedLocationParserTest {
    @Test fun parsesGeoUri() {
        val target = SharedLocationParser.parse("geo:55.751244,37.618423?q=55.751244,37.618423(Red Square)")
        assertNotNull(target)
        assertEquals(55.751244, target!!.latitude, 0.000001)
        assertEquals(37.618423, target.longitude, 0.000001)
        assertEquals("Red Square", target.label)
    }

    @Test fun parsesYandexLongitudeLatitudeLink() {
        val target = SharedLocationParser.parse("https://yandex.ru/maps/?ll=37.618423%2C55.751244", "Красная площадь")
        assertNotNull(target)
        assertEquals(55.751244, target!!.latitude, 0.000001)
        assertEquals(37.618423, target.longitude, 0.000001)
        assertEquals("Красная площадь", target.label)
    }

    @Test fun parsesYandexNavigatorRouteDestination() {
        val target = SharedLocationParser.parse(
            "Маршрут: https://yandex.ru/maps/?rtext=55.700000%2C37.500000~55.751244%2C37.618423",
            "Красная площадь",
        )
        assertNotNull(target)
        assertEquals(55.751244, target!!.latitude, 0.000001)
        assertEquals(37.618423, target.longitude, 0.000001)
    }

    @Test fun parsesOrganizationCoordinatesFromYandexPage() {
        val target = SharedLocationParser.parseYandexPage(
            "<meta itemProp=\"geo\" coordinates=\"37.523546,55.887048\">",
            "Edison Clinics",
        )
        assertNotNull(target)
        assertEquals(55.887048, target!!.latitude, 0.000001)
        assertEquals(37.523546, target.longitude, 0.000001)
        assertEquals("Edison Clinics", target.label)
    }

    @Test fun parsesGoogleMapsQueryCoordinates() {
        val target = SharedLocationParser.parse(
            "https://www.google.com/maps/search/?api=1&query=55.751244%2C37.618423",
            "Красная площадь",
        )
        assertNotNull(target)
        assertEquals(55.751244, target!!.latitude, 0.000001)
        assertEquals(37.618423, target.longitude, 0.000001)
        assertEquals("Красная площадь", target.label)
    }

    @Test fun parsesGoogleMapsPlacePathCoordinates() {
        val target = SharedLocationParser.parse(
            "https://www.google.com/maps/place/Red+Square/@55.751244,37.618423,17z/data=!3m1!4b1",
        )
        assertNotNull(target)
        assertEquals(55.751244, target!!.latitude, 0.000001)
        assertEquals(37.618423, target.longitude, 0.000001)
    }

    @Test fun parsesGoogleMapsDataCoordinates() {
        val target = SharedLocationParser.parse(
            "https://www.google.com/maps/place/Red+Square/data=!4m6!3m5!1s0x0:0x0!8m2!3d55.751244!4d37.618423",
        )
        assertNotNull(target)
        assertEquals(55.751244, target!!.latitude, 0.000001)
        assertEquals(37.618423, target.longitude, 0.000001)
    }
}
