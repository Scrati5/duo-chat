package com.scrat.fitroom

import com.scrat.fitroom.data.Avatar
import com.scrat.fitroom.data.Body
import com.scrat.fitroom.data.Garment
import com.scrat.fitroom.data.GarmentType
import com.scrat.fitroom.data.Gender
import com.scrat.fitroom.data.Look
import com.scrat.fitroom.data.Outfit
import com.scrat.fitroom.data.SizeCharts
import com.scrat.fitroom.data.Slot
import com.scrat.fitroom.data.WardrobeData
import com.scrat.fitroom.render.BodyModel
import com.scrat.fitroom.render.DemoShapes
import com.scrat.fitroom.render.FitEngine
import com.scrat.fitroom.render.GarmentShape
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FitTest {
    private val tee = DemoShapes.shape(DemoShapes.tee)
    private val jeans = DemoShapes.shape(DemoShapes.jeans)
    private val hoodie = DemoShapes.shape(DemoShapes.hoodie)

    private fun g(t: GarmentType, size: String, stretch: Int = 1) =
        Garment("g", "a", "", t, size, stretch = stretch, image = "i", imgW = 600, imgH = 620, createdMs = 1, updatedMs = 1)

    @Test fun teeShapeIsUnderstood() {
        val s = tee
        assertTrue("sleeves", s.hasSleeves)
        assertTrue("armpit near row 156, got ${s.armpitRow}", s.armpitRow in 140..175)
        assertTrue("body width ~330, got ${s.bodyWidthPx}", s.bodyWidthPx in 315f..345f)
        val ang = s.sleeveAngle(1)
        assertTrue("sleeve angle $ang", ang in 40f..80f)
        assertEquals(-1, s.crotchRow)
    }

    @Test fun longSleevesAlongTheBody() {
        val s = hoodie
        assertTrue("sleeves", s.hasSleeves)
        assertTrue("armpit near row 186, got ${s.armpitRow}", s.armpitRow in 160..210)
        assertTrue("body width ~360, got ${s.bodyWidthPx}", s.bodyWidthPx in 330f..380f)
        assertTrue("sleeves reach low, got ${s.sleeveBottomRow}", s.sleeveBottomRow > 350)
        val ang = s.sleeveAngle(1)
        assertTrue("sleeve angle $ang", ang in 15f..45f)
    }

    @Test fun jeansShapeFindsCrotch() {
        val s = jeans
        assertTrue("crotch near 174, got ${s.crotchRow}", s.crotchRow in 165..200)
        assertTrue("waist ${s.waistWidthPx}", s.waistWidthPx in 255f..285f)
        assertTrue("leg ${s.legRun(500, -1)}", s.legRun(500, -1)!!.w in 105..135)
    }

    @Test fun smallShirtIsTightBigShirtIsLoose() {
        val body = BodyModel(Body.default(Gender.MALE), Gender.MALE)
        val shape = tee
        val small = FitEngine.fit(g(GarmentType.TSHIRT, "XS"), shape, body, Gender.MALE)
        val big = FitEngine.fit(g(GarmentType.TSHIRT, "XXL"), shape, body, Gender.MALE)
        val smallChest = small.notes.first { it.zone == "Chest" }
        val bigChest = big.notes.first { it.zone == "Chest" }
        assertTrue("XS on 100cm chest should be tight: $smallChest", smallChest.level < 0)
        assertTrue("XXL should be loose: $bigChest", bigChest.level > 0)
        assertTrue("tight shirt shows strain", small.strain.isNotEmpty())
        // the bigger shirt is drawn wider at the hem and longer
        val n = (small.mesh!!.cols + 1) * small.mesh!!.rows * 2 // first vertex of last row
        val lastRowSmall = small.mesh!!.dst.copyOfRange(n, small.mesh!!.dst.size)
        val lastRowBig = big.mesh!!.dst.copyOfRange(n, big.mesh!!.dst.size)
        val wSmall = lastRowSmall.filterIndexed { i, _ -> i % 2 == 0 }.let { it.max() - it.min() }
        val wBig = lastRowBig.filterIndexed { i, _ -> i % 2 == 0 }.let { it.max() - it.min() }
        assertTrue("big hem $wBig > small hem $wSmall", wBig > wSmall)
        assertTrue("big is longer", lastRowBig[1] > lastRowSmall[1])
    }

    @Test fun pantsLengthAndWaist() {
        val body = BodyModel(Body.default(Gender.MALE), Gender.MALE)
        val shape = jeans
        val ok = FitEngine.fit(g(GarmentType.PANTS, "34x32", 0), shape, body, Gender.MALE)
        val tiny = FitEngine.fit(g(GarmentType.PANTS, "28x30", 0), shape, body, Gender.MALE)
        val huge = FitEngine.fit(g(GarmentType.PANTS, "44x32", 0), shape, body, Gender.MALE)
        assertTrue(ok.notes.first { it.zone == "Waist" }.level in -1..1)
        assertEquals(-2, tiny.notes.first { it.zone == "Waist" }.level)
        assertTrue(huge.notes.first { it.zone == "Waist" }.level >= 1)
        assertTrue(ok.notes.any { it.zone == "Length" })
        // nothing ends up below the floor
        val ys = ok.mesh!!.dst.filterIndexed { i, _ -> i % 2 == 1 }
        assertTrue(ys.max() <= body.floorY + 0.01f)
    }

    @Test fun sizeLabels() {
        val w = SizeCharts.fromLabel("32x30", GarmentType.PANTS, Gender.MALE)
        assertEquals(32 * 2.54f + 2f, w.waistCirc!!, 0.5f)
        assertEquals(30 * 2.54f, w.inseamCm!!, 0.5f)
        val shoe = SizeCharts.fromLabel("10", GarmentType.SHOES, Gender.MALE)
        assertEquals(28f, shoe.innerLengthCm!!, 1.2f)
        val eu = SizeCharts.fromLabel("EU 42", GarmentType.SHOES, Gender.MALE)
        assertEquals(27.5f, eu.innerLengthCm!!, 1.2f)
        val hat = SizeCharts.fromLabel("7 1/4", GarmentType.HAT, Gender.MALE)
        assertEquals(57.8f, hat.headCirc!!, 0.6f)
        val dress = SizeCharts.fromLabel("8", GarmentType.DRESS, Gender.FEMALE)
        assertTrue(dress.chestCirc!! in 95f..100f)
    }

    @Test fun mergeIsOrderIndependent() {
        val a0 = Avatar.starters()[0]
        val edit1 = WardrobeData(avatars = mapOf(a0.id to a0.copy(name = "Ana", updatedMs = 5)))
        val edit2 = WardrobeData(avatars = mapOf(a0.id to a0.copy(name = "Bea", updatedMs = 9)))
        val gar = WardrobeData(garments = mapOf("g" to g(GarmentType.TSHIRT, "M")))
        val out = WardrobeData(outfits = mapOf(a0.id to Outfit(a0.id, mapOf(Slot.TOP to "g"), true, 3)))
        val x = edit1.merge(gar).merge(edit2).merge(out)
        val y = out.merge(edit2).merge(gar).merge(edit1)
        assertEquals(x, y)
        assertEquals("Bea", x.avatar(a0.id)!!.name)
        assertEquals(x, WardrobeData.fromJson(JSONObject(x.toJson().toString())))
        // starters always exist, even with no data
        assertEquals(2, WardrobeData().liveAvatars.size)
        assertEquals(Look.default(Gender.MALE), WardrobeData().avatar("starter-m")!!.look)
    }
}
