package org.nomadpocket.app

import org.junit.Assert.*
import org.junit.Test
import org.nomadpocket.app.map.*

class CameraAndModeTests {
    private fun way(id: Long, hw: String, nodes: List<Pair<Long, ShapePoint>>, unpaved: Boolean = false, oneway: Boolean = false,
                    wheelchair: String? = null, incline: Double? = null, smoothness: String? = null, motorcycle: String? = null) =
        RoadWay(id, hw, "W$id", oneway, nodes.map { it.first }.toLongArray(), nodes.map { it.second.latitude }.toDoubleArray(),
            nodes.map { it.second.longitude }.toDoubleArray(), unpaved, wheelchair, incline, smoothness, motorcycle)

    private val a = ShapePoint(30.0, -97.0)
    private val m = ShapePoint(30.0, -96.995)
    private val b = ShapePoint(30.0, -96.99)
    private val n = ShapePoint(30.002, -96.995)

    /** A direct road through m, and a slightly longer detour through n. */
    private fun twoRoads(hw: String = "residential") = listOf(
        way(1, hw, listOf(1L to a, 2L to m)), way(2, hw, listOf(2L to m, 3L to b)),
        way(3, hw, listOf(1L to a, 4L to n)), way(4, hw, listOf(4L to n, 3L to b)))

    private fun names(r: Route?) = r?.steps?.joinToString(" | ") { it.text } ?: "none"

    @Test fun parseCameras() {
        val json = """{"elements":[
            {"type":"node","id":1,"lat":30.0,"lon":-97.0,"tags":{"man_made":"surveillance","surveillance:type":"ALPR","operator":"City"}},
            {"type":"node","id":2,"lat":30.1,"lon":-97.1,"tags":{"man_made":"surveillance","camera:direction":"90"}},
            {"type":"node","id":3,"lat":30.2,"lon":-97.2,"tags":{"man_made":"surveillance","surveillance:type":"guard"}}]}"""
        val cams = CameraOverpass.parse(json)
        assertEquals(2, cams.size)
        assertTrue(cams[0].alpr); assertEquals("City", cams[0].operatorName)
        assertFalse(cams[1].alpr); assertEquals(90.0, cams[1].direction!!, 0.0)
        assertTrue(CameraOverpass.query(1.0, 2.0, 3.0, 4.0).contains("indoor"))
    }

    @Test fun cameraIndexReach() {
        val idx = CameraIndex(listOf(MappedCamera(1, 30.0, -96.995, false)))
        assertEquals(1, idx.near(a, b).size)
        assertEquals(0, idx.near(ShapePoint(30.002, -97.0), ShapePoint(30.002, -96.99)).size) // ~220 m away
        assertEquals(1, idx.passed(listOf(a, m, b)).size)
        assertTrue(CameraIndex(emptyList()).isEmpty)
    }

    @Test fun avoidCamerasTakesTheDetourWithoutInflatingTime() {
        val idx = CameraIndex(listOf(MappedCamera(1, 30.0, -96.995, true)))
        val plain = RoadGraph(twoRoads(), TravelMode.FOOT, RoutePrefs(), idx).route(a, b)!!
        val avoid = RoadGraph(twoRoads(), TravelMode.FOOT, RoutePrefs(avoidCameras = true), idx).route(a, b)!!
        assertEquals(1, plain.cameras); assertEquals(0, avoid.cameras)
        assertTrue("W3" in names(avoid)); assertFalse("W1" in names(avoid))
        assertTrue(avoid.seconds < CameraIndex.PENALTY_SECONDS * 2) // the penalty steers, it is not trip time
        assertNull(RoadGraph(twoRoads(), TravelMode.FOOT).route(a, b)!!.cameras) // no camera data saved
    }

    @Test fun avoidCamerasIsSoft() {
        // Only road goes past the camera: still routes, and still counts it.
        val only = listOf(way(1, "residential", listOf(1L to a, 2L to m)), way(2, "residential", listOf(2L to m, 3L to b)))
        val idx = CameraIndex(listOf(MappedCamera(1, 30.0, -96.995, false)))
        assertEquals(1, RoadGraph(only, TravelMode.FOOT, RoutePrefs(avoidCameras = true), idx).route(a, b)!!.cameras)
    }

    @Test fun wheelchairRules() {
        fun speed(w: RoadWay) = TravelMode.WHEELCHAIR.speed(w)
        val pts = listOf(1L to a, 2L to b)
        assertNotNull(speed(way(1, "footway", pts)))
        assertNull(speed(way(1, "steps", pts)))
        assertNull(speed(way(1, "path", pts)))
        assertNotNull(speed(way(1, "path", pts, wheelchair = "yes")))
        assertNull(speed(way(1, "footway", pts, wheelchair = "no")))
        assertNull(speed(way(1, "footway", pts, incline = 10.0)))
        assertNotNull(speed(way(1, "footway", pts, incline = 5.0)))
        assertNull(speed(way(1, "footway", pts, smoothness = "very_bad")))
        assertNull(speed(way(1, "footway", pts, unpaved = true)))
        assertEquals(2.0, TravelMode.WHEELCHAIR.extraCost(way(1, "footway", pts, wheelchair = "limited"), 2.0), 0.0)
        assertEquals(RoadWay.parseIncline("-6 %"), 6.0)
        assertNull(RoadWay.parseIncline("up"))
    }

    @Test fun hikePrefersTrails() {
        val road = listOf(way(1, "residential", listOf(1L to a, 2L to m)), way(2, "residential", listOf(2L to m, 3L to b)))
        val trail = listOf(way(3, "path", listOf(1L to a, 4L to n)), way(4, "path", listOf(4L to n, 3L to b)))
        val r = RoadGraph(road + trail, TravelMode.HIKE).route(a, b)!!
        assertTrue("W3" in names(r))
        assertTrue(RoadGraph(road + trail, TravelMode.FOOT).route(a, b)!!.steps.any { "W1" in it.text }) // walkers take the direct road
        assertTrue(r.seconds < 1000) // the road surcharge is routing cost, not trip time
    }

    @Test fun motorcycleRules() {
        val pts = listOf(1L to a, 2L to b)
        assertNull(TravelMode.MOTORCYCLE.speed(way(1, "residential", pts, motorcycle = "no")))
        assertNotNull(TravelMode.MOTORCYCLE.speed(way(1, "residential", pts)))
        assertNull(TravelMode.MOTORCYCLE.speed(way(1, "path", pts)))
        assertNotNull(TravelMode.MOTORCYCLE.speed(way(1, "path", pts, motorcycle = "yes")))
        val ways = listOf(way(1, "motorway", listOf(1L to a, 2L to m)), way(2, "residential", listOf(2L to m, 3L to b)))
        assertFalse(names(RoadGraph(ways, TravelMode.MOTORCYCLE, RoutePrefs(avoidHighways = true)).route(a, b)).contains("W1"))
        assertTrue(TravelMode.MOTORCYCLE.isMotor && TravelMode.HIKE.isOnFoot && TravelMode.BIKE.canAvoidUnpaved && !TravelMode.WHEELCHAIR.canAvoidUnpaved)
    }

    @Test fun savedRoadsWithoutNewTagsStillLoad() {
        val old = org.json.JSONObject("""{"id":1,"hw":"residential","name":"X","oneway":false,"unpaved":false,"nodes":[1,2],"lat":[30.0,30.0],"lon":[-97.0,-96.99]}""")
        val w = RoadWay.fromJson(old)
        assertNull(w.wheelchair); assertNull(w.incline)
        val back = RoadWay.fromJson(way(2, "path", listOf(1L to a, 2L to b), wheelchair = "yes", incline = 3.0, smoothness = "good", motorcycle = "no").toJson())
        assertEquals("yes", back.wheelchair); assertEquals(3.0, back.incline!!, 0.0); assertEquals("no", back.motorcycle)
    }
}
