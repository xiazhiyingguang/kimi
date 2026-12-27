package com.wanderpop.app.ui.buddy

/** The selected tab is the only source of truth for the displayed day. */
internal data class RouteSelection(val tab: Int = 2, val lastDay: Int = 0) {
    fun tabFor(days: Int): Int = tab.coerceIn(0, days.coerceAtLeast(1) + 2)

    fun dayFor(days: Int): Int {
        val count = days.coerceAtLeast(1)
        val current = tabFor(count)
        return if (current in 2..(count + 1)) current - 2 else lastDay.coerceIn(0, count - 1)
    }

    fun isDayTab(days: Int): Boolean = tabFor(days) in 2..(days.coerceAtLeast(1) + 1)

    fun chooseTab(nextTab: Int, days: Int): RouteSelection {
        val next = copy(tab = nextTab.coerceIn(0, days.coerceAtLeast(1) + 2))
        return next.copy(lastDay = next.dayFor(days))
    }

    fun chooseDay(day: Int, days: Int): RouteSelection =
        chooseTab(day.coerceIn(0, days.coerceAtLeast(1) - 1) + 2, days)

    fun withTargetDay(day: Int, days: Int): RouteSelection =
        copy(lastDay = day.coerceIn(0, days.coerceAtLeast(1) - 1))
}

/** Any mixed legacy or out-of-range day value must stay accessible in the pending pool. */
internal fun Plan.itineraryPoolStops(): List<PlanStop> {
    val all = allStopsIncludingPool()
    val count = days.coerceAtLeast(1)
    val hasExplicitDays = all.any { it.dayIndex > 0 }
    return all.filter { stop ->
        stop.dayIndex < 0 || (hasExplicitDays && stop.dayIndex !in 1..count)
    }
}

/** Explicit saves clear the old name/index fallback, including when the final stop is removed. */
internal fun Plan.withItineraryRecords(details: List<PlanStop>): Plan = copy(
    stops = emptyList(),
    stopDetails = details,
    stopPlaces = details.filter { it.dayIndex >= 0 }.map { it.name },
)

/** Rebuild scheduled days while retaining every untouched stop, including unassigned legacy records. */
internal fun Plan.editItineraryDays(
    pool: List<PlanStop> = itineraryPoolStops(),
    edit: (Int, List<PlanStop>) -> List<PlanStop>,
): Plan {
    val scheduled = (0 until days.coerceAtLeast(1)).flatMap { day ->
        val original = stopsForDay(day)
        val next = edit(day, original)
        if (next == original) original.map { it.copy(dayIndex = day + 1) }
        else next.mapIndexed { index, stop ->
            val previous = next.getOrNull(index - 1)
            val sameEdge = previous != null && original.zipWithNext().any { (oldFrom, oldTo) ->
                oldFrom.sameItineraryPlace(previous) && oldTo.sameItineraryPlace(stop)
            }
            stop.copy(dayIndex = day + 1, legMode = if (sameEdge) stop.legMode else "")
        }
    }
    return withItineraryRecords(scheduled + pool.map { it.copy(dayIndex = -1) })
}

internal fun Plan.replaceItineraryDay(day: Int, stops: List<PlanStop>): Plan =
    editItineraryDays { index, current -> if (index == day) stops else current }

internal fun Plan.moveItineraryStops(from: Int, indices: Set<Int>, target: Int?): Plan {
    val count = days.coerceAtLeast(1)
    if (from !in 0 until count || target == from || indices.isEmpty()) return this
    if (target != null && target !in 0 until count) return this
    val moved = stopsForDay(from).filterIndexed { index, _ -> index in indices }
        .map { it.copy(dayIndex = target?.plus(1) ?: -1, startTime = "", endTime = "", legMode = "") }
    if (moved.isEmpty()) return this
    val pool = itineraryPoolStops() + if (target == null) moved else emptyList()
    return editItineraryDays(pool) { day, current ->
        when (day) {
            from -> current.filterIndexed { index, _ -> index !in indices }
            target -> current + moved
            else -> current
        }
    }
}

internal fun Plan.removeItineraryStops(day: Int, indices: Set<Int>): Plan =
    editItineraryDays { currentDay, stops ->
        if (currentDay == day) stops.filterIndexed { index, _ -> index !in indices } else stops
    }

internal fun Plan.updatePoolOccurrence(index: Int, expected: PlanStop, target: Int?): Plan? {
    val pool = itineraryPoolStops().toMutableList()
    if (pool.getOrNull(index) != expected) return null
    if (target != null && target !in 0 until days.coerceAtLeast(1)) return null
    val stop = pool.removeAt(index)
    return editItineraryDays(pool) { day, current ->
        if (day == target) current + stop.copy(dayIndex = day + 1, startTime = "", endTime = "", legMode = "")
        else current
    }
}


private fun PlanStop.sameItineraryPlace(other: PlanStop): Boolean =
    name == other.name && city.cityName() == other.city.cityName() &&
        lat == other.lat && lng == other.lng

/** Planner DTOs carry timing and order, while editable stop metadata belongs to the local plan. */
internal fun mergePlannerSchedule(
    planned: List<PlanStop>,
    originals: List<PlanStop>,
    requireAllOriginals: Boolean,
): List<PlanStop>? {
    val remaining = originals.toMutableList()
    val merged = planned.map { generated ->
        val exact = remaining.indices.filter { remaining[it].sameItineraryPlace(generated) }
        val byName = remaining.indices.filter { index ->
            remaining[index].name == generated.name &&
                remaining[index].city.cityName() == generated.city.cityName()
        }
        if (exact.isEmpty() && byName.size > 1) return null
        val sameDay = exact.firstOrNull { remaining[it].dayIndex == generated.dayIndex }
        val index = sameDay ?: exact.firstOrNull() ?: byName.singleOrNull()
        if (index == null) generated else {
            val original = remaining.removeAt(index)
            original.copy(
                dayIndex = generated.dayIndex, startTime = generated.startTime, endTime = generated.endTime,
                durationMin = generated.durationMin, isIndoor = original.isIndoor || generated.isIndoor,
                isMeal = original.isMeal || generated.isMeal, tip = generated.tip.ifBlank { original.tip },
            )
        }
    }
    if (requireAllOriginals && remaining.isNotEmpty()) return null

    // A custom segment transport belongs to the same origin/destination pair on the same day.
    val originalEdges = originals.groupBy { it.dayIndex }.values.flatMap { it.zipWithNext() }
    return merged.mapIndexed { index, stop ->
        val previous = merged.getOrNull(index - 1)
        val keepLeg = previous != null && previous.dayIndex == stop.dayIndex &&
            originalEdges.any { (from, to) ->
                from.dayIndex == stop.dayIndex && from.sameItineraryPlace(previous) && to.sameItineraryPlace(stop)
            }
        stop.copy(legMode = if (keepLeg) stop.legMode else "")
    }
}

internal fun Plan.mergeLocalRepair(
    targetDay: Int,
    responseDays: List<PlannerDayDto>,
    addedStop: PlanStop? = null,
): Plan? {
    if (targetDay !in 1..days.coerceAtLeast(1)) return null
    val result = responseDays.singleOrNull { it.day == targetDay } ?: return null
    if (responseDays.map { it.day }.sorted() != (1..days.coerceAtLeast(1)).toList()) return null
    // The repair response must refer to the same stops on every locked day. Preserve local
    // time and metadata even if the backend's canonicalization adjusted its returned DTOs.
    for (day in 1..days.coerceAtLeast(1)) {
        if (day == targetDay) continue
        val expected = stopsForDay(day - 1).map { it.name }
        val actual = responseDays.single { it.day == day }.stops.map { it.name }
        if (expected != actual) return null
    }
    val originalDay = stopsForDay(targetDay - 1).map { it.copy(dayIndex = targetDay) }
    val candidates = originalDay + listOfNotNull(addedStop?.copy(dayIndex = targetDay))
    val scheduled = mergePlannerSchedule(flattenPlannerDays(listOf(result)), candidates, requireAllOriginals = false)
        ?: return null
    if (addedStop != null && scheduled.none { it.sameItineraryPlace(addedStop) }) return null
    return replaceItineraryDay(targetDay - 1, scheduled)
}
