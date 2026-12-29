package com.wanderpop.app.ui.buddy

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID
import kotlinx.serialization.Serializable

val transportKeys = listOf("walking", "transit", "driving")
val transportNames = listOf("步行", "公交", "驾车")
val tripThemes = listOf("不限", "人文", "自然", "美食", "拍照", "亲子")
val arrivalSlots = listOf("morning" to "上午到", "afternoon" to "下午到", "evening" to "傍晚到")
val departureSlots = listOf("morning" to "中午走", "afternoon" to "下午走", "evening" to "晚上走")
val companionOptions = listOf("solo" to "独自/好友", "couple" to "情侣", "parents" to "带父母", "family" to "亲子")
val budgetOptions = listOf(0 to "不限预算", 300 to "¥300/天", 500 to "¥500/天", 1000 to "¥1000/天")
val DayPinColors =
    listOf(
        0xff1893f6.toInt(),
        0xff0ea5e9.toInt(),
        0xfff59e0b.toInt(),
        0xff7c5cff.toInt(),
        0xffff5e7e.toInt(),
        0xff0284c7.toInt(),
        0xff3b82f6.toInt(),
    )

private val dining = Regex("餐厅|美食|咖啡|茶社|小吃|火锅|肉夹馍|翠华路|回民街|洒金桥|餐饮")
private val themeTerms =
    mapOf(
        "人文" to Regex("博物|文物|遗址|古|历史|塔|寺|书|城墙|展|文化|钟楼|碑林"),
        "自然" to Regex("公园|湖|江|山|海|河|林|岛|森林|植物"),
        "美食" to dining,
        "拍照" to Regex("夜景|天台|拍照|日落|观景|打卡|花园|摄影|灯"),
        "亲子" to Regex("动物|乐园|儿童|亲子|科技馆|海洋馆|游乐"),
    )

val paceNames = listOf("轻松", "适中", "紧凑")

fun String.cityName() = trim().removeSuffix("市").ifEmpty { trim() }

fun tripDate(time: Long, pattern: String, plusDays: Int = 0): String {
    val cal =
        Calendar.getInstance().apply {
            timeInMillis = time
            add(Calendar.DATE, plusDays)
        }
    return SimpleDateFormat(pattern, Locale.CHINA).format(cal.time)
}

fun parseDateMillis(yyyyMmDd: String): Long? {
    val m = Regex("""(\d{4})-(\d{1,2})-(\d{1,2})""").find(yyyyMmDd.trim()) ?: return null
    val (y, mo, d) = m.destructured
    return runCatching {
        Calendar.getInstance()
            .apply { set(y.toInt(), mo.toInt() - 1, d.toInt(), 12, 0, 0) }
            .timeInMillis
    }.getOrNull()
}

fun legacyWeekday(dates: String): Int {
    val today = Calendar.getInstance()
    val match = Regex("""(?:(\d{4})\.)?(\d{1,2})\.(\d{1,2})""").find(dates)
    if (match != null) {
        val (year, month, date) = match.destructured
        today.set(year.toIntOrNull() ?: today.get(Calendar.YEAR), month.toInt() - 1, date.toInt())
    } else today.add(Calendar.DATE, 1)
    return (today.get(Calendar.DAY_OF_WEEK) + 5) % 7
}

private val CnWeekdays = listOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")

fun departureMillisFor(settings: TripSettings?, dates: String): Long {
    settings?.departure?.takeIf { it > 0L }?.let { return it }
    val cal = Calendar.getInstance()
    val match = Regex("""(?:(\d{4})\.)?(\d{1,2})\.(\d{1,2})""").find(dates)
    if (match != null) {
        val (year, month, date) = match.destructured
        cal.set(year.toIntOrNull() ?: cal.get(Calendar.YEAR), month.toInt() - 1, date.toInt(), 12, 0, 0)
    } else {
        cal.add(Calendar.DATE, 1)
    }
    return cal.timeInMillis
}

fun Plan.departureMillis(): Long = departureMillisFor(settings, dates)

/** Exact Screenshot 5 format: "12.29 周二" */
fun Plan.dayDateLabel(dayZero: Int): String {
    val cal =
        Calendar.getInstance().apply {
            timeInMillis = departureMillis()
            add(Calendar.DATE, dayZero)
        }
    val mmDd = SimpleDateFormat("M.dd", Locale.CHINA).format(cal.time)
    val wk = CnWeekdays[(cal.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)]
    return "$mmDd $wk"
}

/** Exact Screenshot 1 countdown badge: "今天出发" / "明天出发" / "3天后" / "进行中" */
fun Plan.countdownBadge(): String? {
    if (status == "已完成") return null
    val startCal =
        Calendar.getInstance().apply {
            timeInMillis = departureMillis()
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    val todayCal =
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    val diffDays = ((startCal.timeInMillis - todayCal.timeInMillis) / 86_400_000L).toInt()
    val totalDays = days.coerceAtLeast(1)
    return when {
        diffDays > 1 -> "${diffDays}天后"
        diffDays == 1 -> "明天出发"
        diffDays == 0 -> "今天出发"
        diffDays > -totalDays -> "进行中 · 第${-diffDays + 1}天"
        else -> null
    }
}

/** 1-based day numbers that currently have 0 scheduled stops */
fun Plan.emptyDayNumbers(): List<Int> =
    (0 until days.coerceAtLeast(1)).mapNotNull { d -> if (stopsForDay(d).isEmpty()) d + 1 else null }

fun Plan.dayNoteFor(dayOneBased: Int): String = settings?.dayNotes?.get(dayOneBased).orEmpty()

fun Plan.withDayNote(dayOneBased: Int, note: String): Plan {
    val base =
        settings
            ?: TripSettings(
                departure = departureMillis(),
                pace = 1,
                mode = "walking",
                lateStart = false,
                avoidQueues = true,
            )
    val nextNotes =
        if (note.isBlank()) base.dayNotes - dayOneBased
        else base.dayNotes + (dayOneBased to note.trim())
    return copy(settings = base.copy(dayNotes = nextNotes))
}

fun Plan.resolvedChecklist(): List<ChecklistItem> =
    settings?.checklist?.takeIf { it.isNotEmpty() } ?: defaultPackingListFor(this)

fun Plan.withChecklist(next: List<ChecklistItem>): Plan {
    val base =
        settings
            ?: TripSettings(
                departure = departureMillis(),
                pace = 1,
                mode = "walking",
                lateStart = false,
                avoidQueues = true,
            )
    return copy(settings = base.copy(checklist = next))
}

fun defaultPackingListFor(plan: Plan): List<ChecklistItem> {
    val totalDays = plan.days.coerceAtLeast(1)
    val stops = plan.resolvedStops()
    val items = mutableListOf(
        ChecklistItem("id_card", "身份证 / 护照", "证件"),
        ChecklistItem("power_bank", "充电宝与充电线", "数码"),
        ChecklistItem("shoes", "舒适好走的步行鞋", "衣物"),
        ChecklistItem("umbrella", "晴雨伞 / 防晒用品", "随身"),
    )
    if (totalDays >= 2) {
        items.add(ChecklistItem("clothes", "换洗衣物（${totalDays}天）", "衣物"))
        items.add(ChecklistItem("toiletries", "个人洗漱与常备药", "随身"))
    }
    stops
        .filter { !it.booked && (it.name.contains("博物") || it.name.contains("故宫") || it.name.contains("兵马俑") || it.name.contains("鼓浪屿") || it.name.contains("熊猫")) }
        .take(3)
        .forEachIndexed { idx, st ->
            val needsFerry = listOf("鼓浪屿", "轮渡", "渡口", "游船", "岛").any { st.name.contains(it) }
            val ticketLabel = if (needsFerry) "门票/船票" else "门票"
            items.add(ChecklistItem("book_$idx", "提前预约「${st.name}」$ticketLabel", "预约"))
        }
    return items
}

@Serializable
data class ChecklistItem(
    val id: String,
    val label: String,
    val category: String = "随身",
    val checked: Boolean = false,
)

@Serializable
data class TripSettings(
    val departure: Long,
    val pace: Int,
    val mode: String,
    val lateStart: Boolean,
    val avoidQueues: Boolean,
    val theme: String = "不限",
    val arrivalSlot: String = "morning",
    val departureSlot: String = "evening",
    val firstDayStartExact: String = "",
    val lastDayEndExact: String = "",
    val hotelAnchor: PlanStop? = null,
    val dayHotels: Map<Int, PlanStop> = emptyMap(),
    val allowMultiCity: Boolean = false,
    val dailyBudgetCny: Int = 0,
    val companionType: String = "solo",
    val dayNotes: Map<Int, String> = emptyMap(),
    val checklist: List<ChecklistItem> = emptyList(),
) {
    val weekday: Int
        get() =
            (Calendar.getInstance().apply { timeInMillis = departure }.get(Calendar.DAY_OF_WEEK) +
                5) % 7

    val firstDayStartTime: String?
        get() =
            firstDayStartExact.ifBlank {
                when (arrivalSlot) {
                    "afternoon" -> "13:30"
                    "evening" -> "17:30"
                    else -> ""
                }
            }.ifBlank { null }

    val lastDayEndTime: String?
        get() =
            lastDayEndExact.ifBlank {
                when (departureSlot) {
                    "morning" -> "12:30"
                    "afternoon" -> "16:30"
                    else -> ""
                }
            }.ifBlank { null }

    val flags
        get() =
            mapOf(
                "绝不早起" to lateStart,
                "排队超过 20 分钟" to avoidQueues,
                "一天走两万步" to (pace == 0 || companionType == "parents"),
            )

    fun range(days: Int): String {
        val first = tripDate(departure, "yyyy.MM.dd")
        if (days == 1) return first
        val last = tripDate(departure, "yyyy.MM.dd", days - 1)
        return first + " — " + if (first.take(4) == last.take(4)) last.drop(5) else last
    }
}

@Serializable
data class TripDraft(
    val city: String,
    val settings: TripSettings,
    val days: Int = 2,
    val stops: List<PlanStop> = emptyList(),
    val supplement: Boolean = false,
    val customTitle: String = "",
) {
    val target
        get() = ((settings.pace + 2) * days).coerceAtMost(days * 4)

    val active
        get() =
            if (settings.allowMultiCity) stops
            else stops.filter { it.city.cityName() == city }

    val otherCities
        get() = stops.map { it.city.cityName() }.distinct().filter { it.isNotBlank() && it != city }

    val fill
        get() = active.isEmpty() || supplement

    fun changeStops(next: List<PlanStop>): TripDraft =
        if (settings.allowMultiCity) {
            copy(stops = next.distinctBy { it.name.trim() })
        } else {
            copy(
                stops =
                    stops.filterNot { it.city.cityName() == city } + next.distinctBy { it.name.trim() }
            )
        }

    fun ranked(pool: List<PlanStop>): List<PlanStop> {
        val terms = themeTerms[settings.theme] ?: return pool
        return pool.sortedByDescending {
            terms.containsMatchIn(it.name + it.tip) || (settings.theme == "美食" && it.isMeal)
        }
    }

    fun candidates(pool: List<PlanStop>): List<PlanStop> {
        val chosen = active
        if (!fill || chosen.size >= target) return chosen
        val nearby =
            ranked(pool)
                .filter {
                    it.city.cityName() == city &&
                        it.name.isNotBlank() &&
                        it.lat != 0.0 &&
                        it.lng != 0.0
                }
                .distinctBy { it.name }
                .filterNot { p -> chosen.any { it.name == p.name } }
        val meals =
            nearby.filter { it.isMeal }.take((days - chosen.count { it.isMeal }).coerceAtLeast(0))
        return chosen + (meals + nearby).distinctBy { it.name }.take(target - chosen.size)
    }

    fun createEmptyPlan(): Plan {
        val poolStops = active.map { it.copy(dayIndex = -1, startTime = "", endTime = "") }
        return Plan(
            title = customTitle.ifBlank { "$city · ${days}日自由行" },
            stops = emptyList(),
            dates = settings.range(days),
            days = days,
            id = "plan_${UUID.randomUUID()}",
            stopPlaces = emptyList(),
            stopDetails = poolStops,
            settings = settings,
            coverKey = poolStops.firstOrNull()?.coverKey ?: "art_xian",
        )
    }
}

fun initialTrip(s: Studio): TripDraft {
    val templateStops = s.draftTemplateStops
    val templateTitle = s.draftTemplateTitle
    if (templateStops.isNotEmpty()) {
        s.draftTemplateStops = emptyList()
        s.draftTemplateTitle = ""
    }
    val seed = if (templateStops.isEmpty()) (s.draftEntry ?: s.draftStop?.let { places.getOrNull(it) }) else null
    val initialStops = templateStops.ifEmpty { listOfNotNull(seed?.asTripStop()) }
    val city =
        initialStops.firstOrNull()?.city
            .orEmpty()
            .ifBlank { s.draftCity }
            .ifBlank { s.detectedCity }
            .ifBlank { "西安" }
            .cityName()
    val hasMulti = initialStops.map { it.city.cityName() }.distinct().size > 1
    val pace = s.data.prefs.entries.firstOrNull { it.key.startsWith("慢逛") }?.value ?: .5f
    val tomorrow =
        Calendar.getInstance().apply {
            add(Calendar.DATE, 1)
            set(Calendar.HOUR_OF_DAY, 12)
        }
    val suggestedDays =
        when {
            initialStops.size >= 9 -> 3
            initialStops.size >= 4 -> 2
            else -> 2
        }
    return TripDraft(
        city = city,
        settings =
            TripSettings(
                departure = tomorrow.timeInMillis,
                pace =
                    when {
                        s.flag("一天走两万步") || pace < .33f -> 0
                        pace > .67f -> 2
                        else -> 1
                    },
                mode = s.preferredTravelMode(),
                lateStart = s.flag("绝不早起"),
                avoidQueues = s.flag("排队超过 20 分钟"),
                allowMultiCity = hasMulti,
            ),
        days = suggestedDays,
        stops = initialStops,
        customTitle = templateTitle,
    )
}

private val indoors = Regex("博物馆|美术馆|展馆|书店|咖啡|茶社|室内|剧院|酒店")

fun Entry.asTripStop() =
    PlanStop(
        place.trim(),
        city.cityName(),
        address,
        lat,
        lng,
        coverKey.ifBlank { keyForDrawable(image) },
        isMeal = dining.containsMatchIn(place + tag),
        isIndoor = indoors.containsMatchIn(place + tag),
    )

fun LbsPoi.asTripStop(fallback: String) =
    PlanStop(
        title.trim(),
        city.cityName().ifBlank { fallback },
        address,
        lat,
        lng,
        "art_coast",
        isMeal = dining.containsMatchIn(title + category),
        isIndoor = indoors.containsMatchIn(title + category),
    )

// Persist both scheduled stops and unplanned pool stops (dayIndex == -1) in stops_detail JSONB.
fun Plan.cloudRecord(uid: String): SupaPlan {
    val all = allStopsIncludingPool()
    val persistedDetails =
        if (all.isNotEmpty()) all.mapIndexed { i, st -> st.copy(tripSettings = if (i == 0) settings else null) }
        else emptyList()
    return SupaPlan(
        id,
        uid,
        title,
        all.firstOrNull()?.city ?: "西安",
        dates,
        status,
        days,
        resolvedStops().map { it.name },
        persistedDetails,
        coverKey,
    )
}

@Serializable
data class TripPreview(
    val plan: Plan,
    val audit: PlannerAudit?,
    val missing: List<String>,
    val added: List<String>,
    val unplanned: List<PlanStop> = emptyList(),
    val reasoningSteps: List<String> = emptyList(),
    val objectiveBreakdown: ObjectiveBreakdownDto? = null,
    val verifiedSources: List<String> = emptyList(),
    val intercityTransfers: Map<Int, IntercityTransferDto> = emptyMap(),
)

fun TripDraft.preview(response: PlannerGenerateResp): TripPreview {
    require(response.ok && response.audit != null) { "行程体检没有返回结果，请重新规划" }
    val scheduled = flattenPlannerDays(response.daysPlan)
    require(
        response.daysPlan.map { it.day }.sorted() == (1..days).toList() && scheduled.isNotEmpty()
    ) {
        "没有排出有效行程，请调整日期或地点"
    }
    if (!settings.allowMultiCity) {
        require(scheduled.all { it.city.cityName() == city && it.name.isNotBlank() }) {
            "返回的地点与目的地不符，请重新规划"
        }
    }
    val includedNames = scheduled.map { it.name }.toSet()
    val selectedNames = active.map { it.name }

    val serverUnscheduled =
        response.unscheduledStops
            .filterNot { it.name in includedNames }
            .map { st ->
                PlanStop(
                    name = st.name,
                    city = st.city,
                    address = st.address,
                    lat = st.lat,
                    lng = st.lng,
                    coverKey = st.coverKey,
                    dayIndex = -1,
                    durationMin = st.durationMin,
                    isIndoor = st.isIndoor == true,
                    isMeal = st.isMeal == true,
                    tip = st.tip,
                )
            }
    val missingUserStops =
        active
            .filterNot { it.name in includedNames }
            .map { it.copy(dayIndex = -1, startTime = "", endTime = "") }
    val unplannedPool = (missingUserStops + serverUnscheduled).distinctBy { it.name }

    val distinctCities = scheduled.map { it.city.cityName() }.distinct().filter { it.isNotBlank() }
    val autoTitle =
        customTitle.ifBlank {
            if (distinctCities.size > 1) "${distinctCities.take(2).joinToString("·")} ${days}日连游"
            else "$city · ${days}日游"
        }

    val combinedDetails = scheduled + unplannedPool
    val plan =
        Plan(
            title = autoTitle,
            stops = emptyList(),
            dates = settings.range(days),
            days = days,
            id = "plan_${UUID.randomUUID()}",
            stopPlaces = scheduled.map { it.name },
            stopDetails = combinedDetails,
            settings = settings,
            coverKey = scheduled.first().coverKey,
        )

    val transfers =
        response.daysPlan.mapNotNull { dp -> dp.intercityTransfer?.let { dp.day to it } }.toMap()

    val steps = buildList {
        add("校验出发日（${tripDate(settings.departure, "M月d日 E")}起共${days}天）与各景点闭馆/开放时段")
        if (settings.dayHotels.isNotEmpty()) {
            add("已按每天入住酒店（${settings.dayHotels.size} 晚）分别优化早出晚归动线")
        } else {
            settings.hotelAnchor?.let { add("已以「${it.name}」为每日出发与返程锚点优化动线") }
        }
        if (settings.firstDayStartTime != null || settings.lastDayEndTime != null) {
            val arr = settings.firstDayStartTime ?: "常规出发"
            val dep = settings.lastDayEndTime ?: "常规结束"
            add("已按精确首末日边界（首日 $arr 起 · 末日 $dep 止）收紧时间窗")
        }
        if (distinctCities.size > 1) add("已按城市片区聚类规划 ${distinctCities.joinToString(" + ")} 跨城连游")
        add("多约束求解 ${response.elapsedMs} ms · 体检 ${response.audit.score} 分")
    }

    return TripPreview(
        plan = plan,
        audit = response.audit,
        missing = selectedNames - includedNames,
        added = scheduled.map { it.name } - selectedNames.toSet(),
        unplanned = unplannedPool,
        reasoningSteps = steps,
        objectiveBreakdown = response.objectiveBreakdown,
        verifiedSources = response.verifiedSources,
        intercityTransfers = transfers,
    )
}

suspend fun TripDraft.arrange(
    local: List<PlanStop>,
    onStep: ((Int, String) -> Unit)? = null,
): TripPreview {
    val pool = local.toMutableList()
    if (
        fill && active.size < target && (candidates(pool).size < target || settings.theme != "不限")
    ) {
        val keyword =
            when (settings.theme) {
                "人文" -> "博物馆"
                "自然" -> "公园"
                "拍照" -> "观景台"
                "不限" -> "景点"
                else -> settings.theme
            }
        val more = SupabaseStore.searchPois(keyword, city)
        if (pool.isEmpty() && active.isEmpty() && more.isFailure) error("获取推荐地点失败，请重试或手动添加地点")
        val extra =
            more
                .getOrNull()
                .orEmpty()
                .filter { it.city.cityName() == city }
                .map { it.asTripStop(city) }
        if (settings.theme == "不限") pool.addAll(extra) else pool.addAll(0, extra)
    }
    val requested =
        candidates(pool).map { stop ->
            val extra =
                when (settings.pace) {
                    0 -> 20
                    2 -> -15
                    else -> 0
                }
            stop.copy(
                durationMin =
                    if (stop.isMeal) stop.durationMin
                    else (stop.durationMin + extra).coerceIn(30, 240)
            )
        }
    require(requested.isNotEmpty()) { "没有找到同城推荐，请搜索具体地点" }
    val response =
        SupabaseStore.generateSmartPlan(
                city = city,
                days = days,
                candidateStops = requested,
                flags = settings.flags,
                travelMode = settings.mode,
                autoFill = false,
                startWeekday = settings.weekday,
                ensureMeals = fill,
                allowMultiCity = settings.allowMultiCity,
                hotelAnchor = settings.hotelAnchor,
                dayHotels = settings.dayHotels,
                firstDayStart = settings.firstDayStartTime,
                lastDayEnd = settings.lastDayEndTime,
                dailyBudgetCny = settings.dailyBudgetCny,
                companionType = settings.companionType,
                onStep = onStep,
            )
            .getOrThrow()
    return preview(response)
}
