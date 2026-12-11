package com.wolnerman.calories

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** v2.24 : graphique d'évolution du poids (Profil) — regroupement par jour, périodes, tendance, masse grasse. */
class V224Test {
    private val zone: ZoneId = ZoneId.of("America/Martinique")
    private val today: LocalDate = LocalDate.of(2026, 12, 6)
    private fun t(y: Int, m: Int, d: Int, h: Int = 8, min: Int = 0) =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()
    private fun w(y: Int, m: Int, d: Int, kg: Double, h: Int = 8, fat: Double? = null) = BodyMeasure(t(y, m, d, h), kg, fat, "local")

    /** Pesées de la capture : 23 nov. 69,1 ; 24 nov. 68,6 ; 25 nov. 69,0 / 69,0 / 69,1 ; 28 nov. 69,3 ; 2 déc. 68,9 ; 6 déc. 69,2. */
    private val capture = listOf(
        w(2026, 11, 23, 69.1), w(2026, 11, 24, 68.6),
        w(2026, 11, 25, 69.0, 7), w(2026, 11, 25, 69.0, 12), w(2026, 11, 25, 69.1, 19),
        w(2026, 11, 28, 69.3), w(2026, 12, 2, 68.9), w(2026, 12, 6, 69.2),
    )

    @Test fun dailyKeepsLastWeighInOfDay() {
        val d = WeightChartLogic.daily(capture, zone)
        assertEquals(6, d.size)
        assertEquals(listOf(69.1, 68.6, 69.1, 69.3, 68.9, 69.2), d.map { it.kg })
        assertEquals(3, d[2].count)
        assertEquals(LocalDate.of(2026, 11, 25), d[2].date)
    }

    @Test fun trendStableOnCapture() {
        val d = WeightChartLogic.filter(WeightChartLogic.daily(capture, zone), WeightPeriod.D30, today)
        val tr = WeightChartLogic.trend(d)
        assertEquals(TrendKind.STABLE, tr.kind)
        assertEquals(0.1, tr.deltaKg, 1e-9)
        assertEquals("Stable · +0,1 kg", WeightChartLogic.trendBadge(tr))
    }

    @Test fun trendUpDownStableThreshold() {
        fun tr(a: Double, b: Double) = WeightChartLogic.trend(WeightChartLogic.daily(listOf(w(2026, 12, 1, a), w(2026, 12, 5, b)), zone))
        assertEquals(TrendKind.UP, tr(69.0, 69.8).kind)
        assertEquals("En hausse · +0,8 kg", WeightChartLogic.trendBadge(tr(69.0, 69.8)))
        assertEquals(TrendKind.DOWN, tr(69.5, 68.9).kind)
        assertEquals("En baisse · −0,6 kg", WeightChartLogic.trendBadge(tr(69.5, 68.9)))
        assertEquals(TrendKind.STABLE, tr(69.0, 69.3).kind)   // exactement 0,3 → stable
        assertEquals(TrendKind.STABLE, tr(69.3, 69.0).kind)
        assertEquals("Stable · −0,3 kg", WeightChartLogic.trendBadge(tr(69.3, 69.0)))
        assertEquals(TrendKind.UP, tr(69.0, 69.31).kind)
        assertEquals(TrendKind.DOWN, tr(69.31, 69.0).kind)
        assertEquals("Stable · ±0,0 kg", WeightChartLogic.trendBadge(tr(69.2, 69.2)))
    }

    @Test fun zeroOrOneWeighIn() {
        assertTrue(WeightChartLogic.daily(emptyList(), zone).isEmpty())
        val none = WeightChartLogic.trend(emptyList())
        assertEquals(TrendKind.NOT_ENOUGH, none.kind)
        val one = WeightChartLogic.trend(WeightChartLogic.daily(listOf(w(2026, 12, 6, 69.2)), zone))
        assertEquals(TrendKind.NOT_ENOUGH, one.kind)
        assertEquals("Pas assez de pesées", WeightChartLogic.trendBadge(one))
        // deux pesées le même jour = un seul point → pas de tendance
        val sameDay = WeightChartLogic.daily(listOf(w(2026, 12, 6, 69.0, 7), w(2026, 12, 6, 69.4, 20)), zone)
        assertEquals(1, sameDay.size)
        assertEquals(TrendKind.NOT_ENOUGH, WeightChartLogic.trend(sameDay).kind)
    }

    @Test fun periodFilters() {
        val hist = capture + listOf(w(2026, 10, 1, 70.5), w(2026, 8, 15, 71.2))
        val daily = WeightChartLogic.daily(hist, zone)
        val d30 = WeightChartLogic.filter(daily, WeightPeriod.D30, today)
        assertEquals(6, d30.size)
        assertEquals(LocalDate.of(2026, 11, 23), d30.first().date)
        val d90 = WeightChartLogic.filter(daily, WeightPeriod.D90, today)
        assertEquals(7, d90.size)
        assertEquals(LocalDate.of(2026, 10, 1), d90.first().date)
        val all = WeightChartLogic.filter(daily, WeightPeriod.ALL, today)
        assertEquals(8, all.size)
        assertEquals(LocalDate.of(2026, 8, 15), all.first().date)
        // bornes : 30 j = aujourd'hui et les 29 jours précédents
        val edge = WeightChartLogic.daily(listOf(w(2026, 11, 7, 70.0), w(2026, 11, 6, 70.1)), zone)
        assertEquals(1, WeightChartLogic.filter(edge, WeightPeriod.D30, today).size)
        assertEquals("30 j", WeightPeriod.D30.label)
    }

    @Test fun trendDependsOnDisplayedPeriod() {
        val hist = listOf(w(2026, 8, 15, 71.2), w(2026, 12, 1, 69.0), w(2026, 12, 6, 69.2))
        val daily = WeightChartLogic.daily(hist, zone)
        assertEquals(TrendKind.STABLE, WeightChartLogic.trend(WeightChartLogic.filter(daily, WeightPeriod.D30, today)).kind)
        val all = WeightChartLogic.trend(WeightChartLogic.filter(daily, WeightPeriod.ALL, today))
        assertEquals(TrendKind.DOWN, all.kind)
        assertEquals("En baisse · −2,0 kg", WeightChartLogic.trendBadge(all))
    }

    @Test fun fatSeriesEmptyThenFilled() {
        val mergedEmpty = WeightChartLogic.merge(capture, emptyList(), emptyList())
        assertTrue(WeightChartLogic.daily(mergedEmpty, zone).none { it.fatPct != null })

        // masse grasse locale (balance) sur certaines pesées
        val localFat = capture.map { if (it.timeMs == t(2026, 11, 28)) it.copy(fatPct = 31.2) else it }
        val d1 = WeightChartLogic.daily(WeightChartLogic.merge(localFat, emptyList(), emptyList()), zone)
        assertEquals(31.2, d1.first { it.date == LocalDate.of(2026, 11, 28) }.fatPct!!, 0.0)
        assertNull(d1.first { it.date == LocalDate.of(2026, 12, 2) }.fatPct)

        // masse grasse Santé Connect : rattachée à la pesée proche (≤ 2 min), sinon au jour
        val hcFat = listOf(BodyMeasure(t(2026, 12, 2, 8, 1), null, 30.8, "hc"), BodyMeasure(t(2026, 12, 6, 15), null, 30.5, "hc"),
            BodyMeasure(t(2026, 12, 3, 9), null, 95.0, "hc")) // 95 % : valeur aberrante ignorée
        val d2 = WeightChartLogic.daily(WeightChartLogic.merge(capture, emptyList(), hcFat), zone)
        assertEquals(6, d2.size)
        assertEquals(30.8, d2.first { it.date == LocalDate.of(2026, 12, 2) }.fatPct!!, 0.0)
        assertEquals(30.5, d2.first { it.date == LocalDate.of(2026, 12, 6) }.fatPct!!, 0.0)
        assertEquals(2, d2.count { it.fatPct != null })
    }

    @Test fun mergeAvoidsDuplicatesWithHealthConnect() {
        // la même pesée écrite par Calories dans Santé Connect (quelques secondes d'écart) n'est pas comptée deux fois
        val hc = listOf(BodyMeasure(t(2026, 12, 6, 8, 0) + 20_000, 69.2, null, "hc"), BodyMeasure(t(2026, 12, 4, 7), 69.4, null, "hc"))
        val m = WeightChartLogic.merge(capture, hc, emptyList())
        assertEquals(9, m.size)
        val d = WeightChartLogic.daily(m, zone)
        assertEquals(7, d.size)
        assertEquals(69.4, d.first { it.date == LocalDate.of(2026, 12, 4) }.kg, 0.0)
        // valeurs implausibles ignorées
        assertEquals(8, WeightChartLogic.merge(capture, listOf(BodyMeasure(t(2026, 12, 5), 5.0)), emptyList()).size)
    }

    @Test fun axesHaveMarginAndRoundTicks() {
        val a = WeightChartLogic.weightAxis(listOf(68.6, 69.3))
        assertTrue(a.min <= 68.6 - 0.29)
        assertTrue(a.max >= 69.3 + 0.29)
        assertEquals(0.5, a.step, 0.0)
        assertTrue(a.ticks.size in 3..8)
        val flat = WeightChartLogic.weightAxis(listOf(69.0))
        assertTrue(flat.max - flat.min >= 1.0 - 1e-9)
        val f = WeightChartLogic.fatAxis(listOf(30.5, 31.2))
        assertTrue(f.min < 30.5 && f.max > 31.2)
        assertEquals(0.0, WeightChartLogic.xFrac(LocalDate.of(2026, 11, 7), LocalDate.of(2026, 11, 7), LocalDate.of(2026, 12, 7)), 1e-9)
    }

    @Test fun labelsForManyPoints() {
        val few = WeightChartLogic.daily(capture, zone)
        assertEquals(few.indices.toSet(), WeightChartLogic.labelledPoints(few))
        val many = (1..20).map { DayWeight(LocalDate.of(2026, 11, 1).plusDays(it.toLong()), 0, 69.0 + (it % 5) * 0.2) }
        val l = WeightChartLogic.labelledPoints(many)
        assertTrue(0 in l && 19 in l)
        assertTrue(l.size <= 4)
    }
}
