package com.wolnerman.calories

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

private val W_GREEN = Color(0xFF2E7D32)
private val W_FAT = Color(0xFFEF6C00)
private val W_GRID = Color(0x1F000000)
private val W_UP = Color(0xFFC62828)
private val W_DOWN = Color(0xFF1565C0)

/**
 * v2.24 : « Évolution du poids » dans la carte Balance pèse-personne de l'onglet Profil.
 * [measures] = pesées locales + pesées / masse grasse lues dans Santé Connect (fusionnées, sans doublon).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeightEvolutionSection(measures: List<BodyMeasure>, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()) {
    val all = remember(measures, zone) { WeightChartLogic.daily(measures, zone) }
    if (all.isEmpty()) return
    var periodName by rememberSaveable { mutableStateOf(WeightPeriod.D30.name) }
    val period = WeightPeriod.valueOf(periodName)
    val days = remember(all, period, today) { WeightChartLogic.filter(all, period, today) }
    var selected by remember(days) { mutableStateOf<Int?>(null) }
    val trend = remember(days) { WeightChartLogic.trend(days) }
    val hasFat = days.any { it.fatPct != null }

    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Évolution du poids", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.CenterVertically).padding(end = 8.dp))
                TrendBadge(trend)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WeightPeriod.values().forEach { p ->
                    FilterChip(selected = period == p, onClick = { periodName = p.name }, label = { Text(p.label) })
                }
            }
            if (days.isEmpty()) {
                Text("Aucune pesée sur les ${period.days} derniers jours. Choisis « Tout » pour voir l'historique.",
                    style = MaterialTheme.typography.bodySmall, color = Color.Gray)
            } else {
                if (trend.kind != TrendKind.NOT_ENOUGH) {
                    Text("${WeightChartLogic.kg(trend.fromKg!!)} kg le ${WeightChartLogic.dayMonth(trend.from!!)} → " +
                        "${WeightChartLogic.kg(trend.toKg!!)} kg le ${WeightChartLogic.dayMonth(trend.to!!)}",
                        style = MaterialTheme.typography.bodySmall, color = Color.DarkGray)
                } else {
                    Text("Une seule pesée sur cette période : la tendance s'affichera dès la suivante.",
                        style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
                WeightLineChart(days, selected) { selected = it }
                val sel = selected?.let { days.getOrNull(it) }
                if (sel != null) {
                    Text("Pesée du ${WeightChartLogic.dayMonth(sel.date)} : ${WeightChartLogic.kg(sel.kg)} kg" +
                        (sel.fatPct?.let { " · masse grasse ${WeightChartLogic.pct(it)}" } ?: "") +
                        (if (sel.count > 1) " (${sel.count} pesées ce jour, dernière retenue)" else ""),
                        style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = W_GREEN)
                }
                LegendRow(hasFat)
                if (!hasFat) Text("La courbe de masse grasse s’ajoutera ici dès que ta balance la transmettra.",
                    style = MaterialTheme.typography.labelSmall, color = Color.Gray)
                Text("Une valeur par jour (dernière pesée du jour). Touche un point pour voir le détail.",
                    style = MaterialTheme.typography.labelSmall, color = Color.Gray)
            }
        }
    }
}

@Composable
private fun TrendBadge(t: WeightTrend) {
    val col = when (t.kind) {
        TrendKind.UP -> W_UP; TrendKind.DOWN -> W_DOWN; TrendKind.STABLE -> W_GREEN; TrendKind.NOT_ENOUGH -> Color.Gray
    }
    Surface(color = col.copy(alpha = 0.13f), shape = MaterialTheme.shapes.small) {
        Text((WeightChartLogic.arrow(t.kind) + " ").trimStart() + WeightChartLogic.trendBadge(t), color = col,
            fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
    }
}

@Composable
private fun LegendRow(hasFat: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        LegendItem(W_GREEN, "Poids (kg)")
        if (hasFat) LegendItem(W_FAT, "Masse grasse (%)")
    }
}

@Composable
private fun LegendItem(c: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(10.dp).background(c, CircleShape))
        Text(label, style = MaterialTheme.typography.labelSmall, color = Color.DarkGray)
    }
}

/** Courbe du poids (axe gauche, kg) et, si disponible, de la masse grasse (axe droit, %, orange). */
@Composable
private fun WeightLineChart(days: List<DayWeight>, selected: Int?, onSelect: (Int?) -> Unit) {
    val dens = androidx.compose.ui.platform.LocalDensity.current.density
    val hasFat = days.any { it.fatPct != null }
    val wAxis = remember(days) { WeightChartLogic.weightAxis(days.map { it.kg }) }
    val fAxis = remember(days) { WeightChartLogic.fatAxis(days.mapNotNull { it.fatPct }) }
    val (xStart, xEnd) = remember(days) { WeightChartLogic.xRange(days) }
    val labelled = remember(days) { WeightChartLogic.labelledPoints(days) }
    val tap by rememberUpdatedState(onSelect)

    Canvas(Modifier.fillMaxWidth().height(210.dp).pointerInput(days, xStart, xEnd) {
        detectTapGestures { p ->
            val left = 34f * dens; val right = size.width - (if (hasFat) 36f else 10f) * dens
            if (days.isEmpty()) return@detectTapGestures
            val xs = days.map { left + (right - left) * WeightChartLogic.xFrac(it.date, xStart, xEnd).toFloat() }
            val i = xs.indices.minByOrNull { abs(xs[it] - p.x) } ?: return@detectTapGestures
            tap(if (selected == i) null else i)
        }
    }) {
        val nc = drawContext.canvas.nativeCanvas
        val left = 34f * dens
        val right = size.width - (if (hasFat) 36f else 10f) * dens
        val top = 20f * dens          // place pour les étiquettes de valeur
        val bottom = size.height - 22f * dens
        val h = bottom - top
        val axisPaint = android.graphics.Paint().apply { color = android.graphics.Color.GRAY; textSize = 10f * dens; isAntiAlias = true }
        val valPaint = android.graphics.Paint().apply {
            color = 0xFF1B5E20.toInt(); textSize = 10f * dens; isAntiAlias = true; isFakeBoldText = true
            textAlign = android.graphics.Paint.Align.CENTER
        }
        val fatPaint = android.graphics.Paint().apply {
            color = 0xFFE65100.toInt(); textSize = 10f * dens; isAntiAlias = true; textAlign = android.graphics.Paint.Align.CENTER
        }
        val datePaint = android.graphics.Paint().apply {
            color = android.graphics.Color.GRAY; textSize = 10f * dens; isAntiAlias = true; textAlign = android.graphics.Paint.Align.CENTER
        }
        fun xOf(d: LocalDate) = left + (right - left) * WeightChartLogic.xFrac(d, xStart, xEnd).toFloat()
        fun yW(v: Double) = bottom - h * wAxis.frac(v).toFloat()
        fun yF(v: Double) = bottom - h * fAxis.frac(v).toFloat()

        // Grille + axe gauche (kg)
        for (t in wAxis.ticks) {
            val y = yW(t)
            drawLine(W_GRID, Offset(left, y), Offset(right, y), 1f)
            nc.drawText(WeightChartLogic.kg(t), 0f, y + axisPaint.textSize / 3f, axisPaint)
        }
        // Axe droit (%)
        if (hasFat) {
            val rp = android.graphics.Paint(axisPaint).apply { color = 0xFFEF6C00.toInt() }
            for (t in fAxis.ticks) nc.drawText(WeightChartLogic.kg(t), right + 4f * dens, yF(t) + rp.textSize / 3f, rp)
        }

        val pts = days.map { Offset(xOf(it.date), yW(it.kg)) }

        // Aire douce sous la courbe du poids
        if (pts.size >= 2) {
            val area = Path().apply {
                moveTo(pts.first().x, bottom); pts.forEach { lineTo(it.x, it.y) }; lineTo(pts.last().x, bottom); close()
            }
            drawPath(area, W_GREEN.copy(alpha = 0.08f))
            val line = Path().apply { moveTo(pts.first().x, pts.first().y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
            drawPath(line, W_GREEN, style = Stroke(width = 2.5f * dens, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        // Masse grasse (segments entre jours consécutifs qui en ont une)
        if (hasFat) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(8f * dens, 5f * dens))
            val fp = days.mapIndexedNotNull { i, d -> d.fatPct?.let { i to Offset(xOf(d.date), yF(it)) } }
            for (k in 1 until fp.size) if (fp[k].first == fp[k - 1].first + 1)
                drawLine(W_FAT, fp[k - 1].second, fp[k].second, 2f * dens, pathEffect = dash)
            fp.forEach { (_, o) -> drawCircle(W_FAT, 3.5f * dens, o) }
        }

        // Points du poids
        pts.forEachIndexed { i, o ->
            if (selected == i) {
                drawLine(Color(0x552E7D32), Offset(o.x, top), Offset(o.x, bottom), 1.5f * dens)
                drawCircle(W_GREEN.copy(alpha = 0.25f), 9f * dens, o)
            }
            drawCircle(Color.White, 5f * dens, o)
            drawCircle(W_GREEN, 3.5f * dens, o)
        }

        // Valeurs (kg) au-dessus des points, sans chevauchement
        val placed = mutableListOf<Pair<Float, Float>>() // [x gauche, x droite] des étiquettes déjà posées
        val order = (labelled + listOfNotNull(selected)).sortedByDescending { it == selected || it == pts.lastIndex }
        for (i in order) {
            val txt = WeightChartLogic.kg(days[i].kg)
            val w = valPaint.measureText(txt)
            val cx = pts[i].x.coerceIn(left + w / 2, size.width - w / 2)
            val l = cx - w / 2 - 2f * dens; val r = cx + w / 2 + 2f * dens
            if (i != selected && placed.any { l < it.second && r > it.first }) continue
            placed += l to r
            var y = pts[i].y - 8f * dens
            if (y - valPaint.textSize < 0f) y = pts[i].y + valPaint.textSize + 10f * dens
            nc.drawText(txt, cx, y, valPaint)
        }
        if (hasFat) days.forEachIndexed { i, d ->
            d.fatPct?.let { if (i in labelled || selected == i) nc.drawText(WeightChartLogic.kg(it), pts[i].x, yF(it) + fatPaint.textSize + 6f * dens, fatPaint) }
        }

        // Dates sous l'axe : premier et dernier jour, puis jours intermédiaires si la place le permet
        val labels = days.mapIndexed { i, d -> i to WeightChartLogic.dayMonth(d.date) }
        val boxes = mutableListOf<Pair<Float, Float>>()
        fun put(i: Int, txt: String, force: Boolean) {
            val w = datePaint.measureText(txt)
            val cx = pts[i].x.coerceIn(w / 2, size.width - w / 2)
            val l = cx - w / 2 - 4f * dens; val r = cx + w / 2 + 4f * dens
            if (!force && boxes.any { l < it.second && r > it.first }) return
            boxes += l to r
            nc.drawText(txt, cx, size.height - 4f * dens, datePaint)
        }
        if (labels.isNotEmpty()) {
            put(0, labels.first().second, true)
            if (labels.size > 1) put(labels.lastIndex, labels.last().second, true)
            for (k in 1 until labels.lastIndex) put(k, labels[k].second, false)
        }
        drawLine(Color(0x33000000), Offset(left, bottom), Offset(right, bottom), 1f)
    }
}
