package com.turni.calendario.ui.screens

import com.turni.calendario.model.AssignedShift
import com.turni.calendario.model.ShiftCategory
import com.turni.calendario.model.ShiftDefinition
import com.turni.calendario.model.sortedChronologically

internal data class ShiftMetric(val definition:ShiftDefinition,val count:Int,val hours:Float)

internal data class ReportDistributionSlice(
    val id: String,
    val label: String,
    val count: Int,
    val hours: Float,
    val isOther: Boolean = false,
    val definition: ShiftDefinition? = null,
    val members: List<ShiftMetric> = emptyList(),
)

internal fun reportGroupedDistribution(
    metrics: List<ShiftMetric>,
    periodDays: Int,
): List<ReportDistributionSlice> {
    if (metrics.isEmpty()) return emptyList()
    val sorted = metrics
        .withIndex()
        .sortedWith(
            compareByDescending<IndexedValue<ShiftMetric>> { it.value.count }
                .thenByDescending { it.value.hours }
                .thenBy { it.index }
        )
        .map { it.value }
    val total = sorted.sumOf { it.count }
    val isMajor: (ShiftMetric) -> Boolean = if (periodDays <= 35) {
        { m -> m.count >= 4 || (total < 12 && m.count >= 2 && m.count.toFloat() / total >= 0.15f) }
    } else {
        { m -> m.count >= 2 && (m.count.toFloat() / total) >= 0.08f }
    }
    var (major, minor) = sorted.partition(isMajor)
    if (major.isEmpty()) {
        val keepCount = minOf(4, sorted.size)
        major = sorted.take(keepCount)
        minor = sorted.drop(keepCount)
    }
    val slices = major.map { m ->
        ReportDistributionSlice(
            id = m.definition.id,
            label = m.definition.name,
            count = m.count,
            hours = m.hours,
            isOther = false,
            definition = m.definition,
            members = listOf(m),
        )
    }.toMutableList()
    if (minor.isNotEmpty()) {
        slices += ReportDistributionSlice(
            id = "__other__",
            label = "Altro",
            count = minor.sumOf { it.count },
            hours = minor.sumOf { it.hours.toDouble() }.toFloat(),
            isOther = true,
            definition = null,
            members = minor,
        )
    }
    return slices
}

internal fun AssignedShift.effectiveOvertimeHours(): Float {
    val legacy = if (overtimeHours.isFinite()) overtimeHours.coerceAtLeast(0f) else 0f
    val start = if (startOvertimeHours.isFinite()) startOvertimeHours.coerceAtLeast(0f) else 0f
    val end = if (endOvertimeHours.isFinite()) endOvertimeHours.coerceAtLeast(0f) else 0f
    return maxOf(legacy, start + end)
}

internal fun AssignedShift.effectivePermissionHours(): Float {
    val legacy = if (permissionHours.isFinite()) permissionHours.coerceAtLeast(0f) else 0f
    val start = if (startPermissionHours.isFinite()) startPermissionHours.coerceAtLeast(0f) else 0f
    val end = if (endPermissionHours.isFinite()) endPermissionHours.coerceAtLeast(0f) else 0f
    return maxOf(legacy, start + end)
}

/** Identity follows the model ID, never a translated name, abbreviation or category. */
internal fun reportMetrics(assignments:List<AssignedShift>,definitions:List<ShiftDefinition>):List<ShiftMetric> {
    val byDefinition=assignments.groupBy { it.shiftDefId }
    return definitions.sortedChronologically().mapNotNull { definition ->
        val matching=byDefinition[definition.id].orEmpty()
        if(matching.isEmpty()) null else ShiftMetric(definition,matching.size,
            if(definition.category==ShiftCategory.LAVORO) matching.sumOf { shift ->
                val baseHours = definition.copy(
                    startTime = shift.customStartTime ?: definition.startTime,
                    endTime = shift.customEndTime ?: definition.endTime
                ).durationHoursFloat
                val perm = if (definition.isAllDay) 0f else shift.effectivePermissionHours().coerceIn(0f, baseHours)
                (baseHours - perm).toDouble() + shift.effectiveOvertimeHours()
            }.toFloat() else 0f)
    }
}

/** No Formatter/locale allocations on animation frames; unchanged values reuse their label. */
internal class ReportCountLabel(private val decimal:Boolean,private val suffix:String) {
    private var previous:Int?=null
    private var label=""
    fun at(step:Int):String {
        if(previous!=step){
            previous=step
            val magnitude=kotlin.math.abs(step.toLong())
            label=(if(decimal)(if(step<0)"-" else "")+"${magnitude/10},${magnitude%10}" else step.toString())+suffix
        }
        return label
    }
}
