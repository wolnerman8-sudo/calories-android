package com.wolnerman.calories

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * v2.24 : graphique d'évolution du poids (onglet Profil, carte « Balance pèse-personne »).
 * Logique pure (aucun Android) : fusion des sources, regroupement par jour, périodes, tendance, axes.
 * Aucune valeur n'est inventée : uniquement les pesées enregistrées par Calories ou lues dans Santé Connect.
 */

/** Mesure de poids et/ou de masse grasse, quelle que soit la source. */
data class BodyMeasure(val timeMs: Long, val kg: Double? = null, val fatPct: Double? = null, val source: String = "")

/** Un jour de pesée : dernière pesée du jour (+ dernière masse grasse connue ce jour-là, si présente). */
data class DayWeight(val date: LocalDate, val timeMs: Long, val kg: Double, val fatPct: Double? = null, val count: Int = 1)

enum class WeightPeriod(val days: Int?, val label: String) {
    D30(30, "30 j"), D90(90, "90 j"), ALL(null, "Tout");
}

enum class TrendKind { UP, DOWN, STABLE, NOT_ENOUGH }

data class WeightTrend(val kind: TrendKind, val deltaKg: Double, val fromKg: Double?, val toKg: Double?,
                       val from: LocalDate?, val to: LocalDate?)

/** Échelle d'axe : bornes « rondes » et pas entre deux graduations. */
data class AxisScale(val min: Double, val max: Double, val step: Double) {
    val ticks: List<Double> get() {
        val n = ((max - min) / step).roundToInt()
        return (0..n).map { Math.round((min + it * step) * 100.0) / 100.0 }
    }
    fun frac(v: Double): Double = if (max > min) (v - min) / (max - min) else 0.5
}

object WeightChartLogic {
    /** Seuil « Stable » : écart ≤ 0,3 kg entre la première et la dernière pesée de la période affichée. */
    const val STABLE_KG = 0.3
    /** Deux mesures de poids à moins de 2 min et à moins de 0,05 kg = la même pesée (règle déjà utilisée par la balance). */
    const val MERGE_MS = WeighInRules.DEDUPE_MS
    private val FR = Locale.FRENCH

    fun dateOf(timeMs: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(timeMs).atZone(zone).toLocalDate()

    /**
     * Fusionne les pesées locales de Calories et celles lues dans Santé Connect.
     * Une pesée de Santé Connect déjà présente localement (même poids à ±0,05 kg, à moins de 2 min) n'est pas ajoutée deux fois.
     * La masse grasse de Santé Connect est rattachée à la pesée la plus proche (≤ 2 min), sinon gardée seule.
     */
    fun merge(local: List<BodyMeasure>, hcWeights: List<BodyMeasure>, hcFat: List<BodyMeasure>): List<BodyMeasure> {
        val out = local.filter { it.kg != null && ProfileWeight.plausible(it.kg) }.toMutableList()
        for (w in hcWeights) {
            val kg = w.kg ?: continue
            if (!ProfileWeight.plausible(kg)) continue
            if (out.none { it.kg != null && abs(it.timeMs - w.timeMs) <= MERGE_MS && abs(it.kg - kg) < 0.05 }) out += w.copy(kg = kg)
        }
        for (f in hcFat) {
            val pct = f.fatPct?.takeIf { it in 1.0..80.0 } ?: continue
            val i = out.indices.filter { out[it].kg != null && abs(out[it].timeMs - f.timeMs) <= MERGE_MS }
                .minByOrNull { abs(out[it].timeMs - f.timeMs) }
            if (i != null) { if (out[i].fatPct == null) out[i] = out[i].copy(fatPct = pct) }
            else out += BodyMeasure(f.timeMs, null, pct, f.source)
        }
        return out.sortedBy { it.timeMs }
    }

    /** Une valeur par jour : la dernière pesée du jour (ex. 25 nov. 69,0 / 69,0 / 69,1 → 69,1). */
    fun daily(measures: List<BodyMeasure>, zone: ZoneId = ZoneId.systemDefault()): List<DayWeight> {
        val byDay = measures.filter { it.kg != null && ProfileWeight.plausible(it.kg) }
            .groupBy { dateOf(it.timeMs, zone) }
        val fatByDay = measures.filter { it.fatPct != null && it.fatPct in 1.0..80.0 }
            .groupBy { dateOf(it.timeMs, zone) }
        return byDay.keys.sorted().map { d ->
            val list = byDay.getValue(d).sortedBy { it.timeMs }
            val last = list.last()
            val fat = last.fatPct ?: fatByDay[d]?.maxByOrNull { it.timeMs }?.fatPct
            DayWeight(d, last.timeMs, last.kg!!, fat, list.size)
        }
    }

    /** Jours de la période : [aujourd'hui − (n − 1) ; aujourd'hui] pour 30 j / 90 j, tout l'historique pour « Tout ». */
    fun filter(days: List<DayWeight>, period: WeightPeriod, today: LocalDate): List<DayWeight> {
        val n = period.days ?: return days.sortedBy { it.date }
        val start = today.minusDays((n - 1).toLong())
        return days.filter { !it.date.isBefore(start) && !it.date.isAfter(today) }.sortedBy { it.date }
    }

    /** Tendance = dernière pesée − première pesée de la période affichée. */
    fun trend(days: List<DayWeight>): WeightTrend {
        if (days.size < 2) return WeightTrend(TrendKind.NOT_ENOUGH, 0.0, days.firstOrNull()?.kg, days.firstOrNull()?.kg,
            days.firstOrNull()?.date, days.firstOrNull()?.date)
        val a = days.first(); val b = days.last()
        val delta = Math.round((b.kg - a.kg) * 10.0) / 10.0
        val kind = when {
            abs(b.kg - a.kg) <= STABLE_KG + 1e-9 -> TrendKind.STABLE
            b.kg > a.kg -> TrendKind.UP
            else -> TrendKind.DOWN
        }
        return WeightTrend(kind, delta, a.kg, b.kg, a.date, b.date)
    }

    fun deltaText(delta: Double): String {
        val d = Math.round(delta * 10.0) / 10.0
        return when {
            d > 0 -> String.format(FR, "+%.1f kg", d)
            d < 0 -> String.format(FR, "−%.1f kg", -d)
            else -> "±0,0 kg"
        }
    }

    fun trendLabel(t: WeightTrend): String = when (t.kind) {
        TrendKind.UP -> "En hausse"
        TrendKind.DOWN -> "En baisse"
        TrendKind.STABLE -> "Stable"
        TrendKind.NOT_ENOUGH -> "Pas assez de pesées"
    }

    /** Texte du badge, ex. « Stable · +0,1 kg ». */
    fun trendBadge(t: WeightTrend): String =
        if (t.kind == TrendKind.NOT_ENOUGH) trendLabel(t) else "${trendLabel(t)} · ${deltaText(t.deltaKg)}"

    fun arrow(kind: TrendKind): String = when (kind) {
        TrendKind.UP -> "↗"; TrendKind.DOWN -> "↘"; TrendKind.STABLE -> "→"; TrendKind.NOT_ENOUGH -> ""
    }

    fun kg(v: Double): String = String.format(FR, "%.1f", v)
    fun pct(v: Double): String = String.format(FR, "%.1f %%", v)
    private val DM = DateTimeFormatter.ofPattern("d MMM", FR)
    fun dayMonth(d: LocalDate): String = d.format(DM)

    /** Axe du poids (kg) : marge, pas de 0,5 kg minimum (1, 2, 5… si l'écart est grand), bornes arrondies au pas. */
    fun weightAxis(values: List<Double>): AxisScale {
        if (values.isEmpty()) return AxisScale(0.0, 1.0, 0.5)
        val lo = values.min(); val hi = values.max()
        val pad = max(0.3, (hi - lo) * 0.15)
        val span = (hi + pad) - (lo - pad)
        val step = when {
            span <= 3.0 -> 0.5
            span <= 6.0 -> 1.0
            span <= 12.0 -> 2.0
            else -> 5.0
        }
        var min = floor((lo - pad) / step) * step
        var max = ceil((hi + pad) / step) * step
        if (max - min < 2 * step - 1e-9) { min -= step; max += step }
        return AxisScale(r2(min), r2(max), step)
    }

    /** Axe secondaire de la masse grasse (%) : pas de 1 % minimum. */
    fun fatAxis(values: List<Double>): AxisScale {
        if (values.isEmpty()) return AxisScale(0.0, 1.0, 0.5)
        val lo = values.min(); val hi = values.max()
        val pad = max(0.5, (hi - lo) * 0.15)
        val span = (hi + pad) - (lo - pad)
        val step = when {
            span <= 6.0 -> 1.0
            span <= 12.0 -> 2.0
            else -> 5.0
        }
        var min = max(0.0, floor((lo - pad) / step) * step)
        var max = ceil((hi + pad) / step) * step
        if (max - min < 2 * step - 1e-9) { max += step; if (min - step >= 0) min -= step }
        return AxisScale(r2(min), r2(max), step)
    }

    private fun r2(v: Double) = Math.round(v * 100.0) / 100.0

    /** Position horizontale d'un jour (0 = début, 1 = fin), proportionnelle aux dates réelles. */
    fun xRange(days: List<DayWeight>): Pair<LocalDate, LocalDate> {
        if (days.isEmpty()) return LocalDate.EPOCH to LocalDate.EPOCH.plusDays(2)
        val first = days.first().date; val last = days.last().date
        return if (first == last) first.minusDays(1) to last.plusDays(1) else first to last
    }

    fun xFrac(d: LocalDate, start: LocalDate, end: LocalDate): Double {
        val total = ChronoUnit.DAYS.between(start, end).toDouble()
        return if (total <= 0) 0.5 else ChronoUnit.DAYS.between(start, d) / total
    }

    /**
     * Indices des points à étiqueter avec leur valeur : tous si ≤ 8 points, sinon premier, dernier, minimum et maximum.
     */
    fun labelledPoints(days: List<DayWeight>): Set<Int> {
        if (days.size <= 8) return days.indices.toSet()
        val minI = days.indices.minByOrNull { days[it].kg }!!
        val maxI = days.indices.maxByOrNull { days[it].kg }!!
        return setOf(0, days.lastIndex, minI, maxI)
    }
}
