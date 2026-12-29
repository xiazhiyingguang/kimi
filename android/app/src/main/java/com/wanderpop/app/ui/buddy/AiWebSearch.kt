package com.wanderpop.app.ui.buddy

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
data class WebSource(
    val title: String,
    val url: String,
    val snippet: String = "",
    val source: String = "网页",
)

data class WebSearchBundle(
    val query: String,
    val sources: List<WebSource> = emptyList(),
    val weatherSummary: String = "",
    val promptContext: String = "",
)

object AiWebSearch {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val http =
        OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

    private val smallTalkSet =
        setOf("你好", "hi", "hello", "嗨", "在吗", "谢谢", "感谢", "早安", "晚安", "好的", "收到", "哈哈", "哈哈哈", "ok", "嗯", "嗯嗯")

    private val weatherKeywords =
        listOf("天气", "气温", "温度", "下雨", "降雨", "穿衣", "穿什么", "冷不冷", "热不热", "预报", "晴天", "阴天", "下雪", "台风", "风大")

    private val cityCoordTable =
        mapOf(
            "西安" to (34.265 to 108.954),
            "北京" to (39.904 to 116.407),
            "上海" to (31.230 to 121.473),
            "杭州" to (30.274 to 120.155),
            "成都" to (30.572 to 104.066),
            "重庆" to (29.563 to 106.551),
            "南京" to (32.060 to 118.796),
            "厦门" to (24.479 to 118.089),
            "大理" to (25.606 to 100.267),
            "丽江" to (26.872 to 100.233),
            "青岛" to (36.067 to 120.382),
            "长沙" to (28.228 to 112.938),
            "广州" to (23.129 to 113.264),
            "深圳" to (22.543 to 114.057),
            "苏州" to (31.298 to 120.585),
            "三亚" to (18.252 to 109.512),
            "武汉" to (30.592 to 114.305),
            "哈尔滨" to (45.803 to 126.535),
            "天津" to (39.084 to 117.200),
            "昆明" to (25.040 to 102.712),
            "洛阳" to (34.619 to 112.454),
            "桂林" to (25.274 to 110.299),
            "拉萨" to (29.650 to 91.140),
            "香港" to (22.319 to 114.169),
            "澳门" to (22.198 to 113.543),
            "东京" to (35.676 to 139.650),
            "大阪" to (34.693 to 135.502),
            "京都" to (35.011 to 135.768),
            "首尔" to (37.566 to 126.978),
            "新加坡" to (1.352 to 103.819),
            "曼谷" to (13.756 to 100.501),
        )

    fun shouldSearch(userText: String, enabled: Boolean): Boolean {
        if (!enabled) return false
        val q = userText.trim().lowercase()
        if (q.length < 2) return false
        if (q in smallTalkSet) return false
        if (q == "查行程硬伤" || q == "整理最近碎碎念") return false
        return true
    }

    suspend fun search(
        userText: String,
        cityHint: String = "",
        userLat: Double? = null,
        userLng: Double? = null,
    ): WebSearchBundle =
        withContext(Dispatchers.IO) {
            val cleanQ = userText.trim()
            if (cleanQ.isBlank()) return@withContext WebSearchBundle(cleanQ)

            val explicitCity =
                PlaceRecommender.detectExplicitCityInQuery(cleanQ)
                    ?: cityCoordTable.keys.firstOrNull { cleanQ.contains(it) }
            val effectiveCity = explicitCity ?: cityHint.cityName()
            val needsWeather = weatherKeywords.any { cleanQ.contains(it) }
            val searchQuery =
                if (effectiveCity.isNotBlank() && !cleanQ.contains(effectiveCity) &&
                    (needsWeather || cleanQ.length <= 16)
                ) {
                    "$effectiveCity $cleanQ"
                } else {
                    cleanQ
                }

            val result =
                withTimeoutOrNull(4500L) {
                    coroutineScope {
                        val bingDef = async { runCatching { searchBingChina(searchQuery) }.getOrDefault(emptyList()) }
                        val baikeDef = async {
                            val entity = extractEntityForBaike(cleanQ)
                            if (entity.isNotBlank()) runCatching { fetchBaiduBaike(entity) }.getOrNull()
                            else null
                        }
                        val weatherDef = async {
                            if (needsWeather) {
                                val coord =
                                    cityCoordTable[effectiveCity]
                                        ?: if (userLat != null && userLng != null) (userLat to userLng) else null
                                if (coord != null) {
                                    runCatching { fetchOpenMeteoWeather(effectiveCity.ifBlank { "当前位置" }, coord.first, coord.second) }
                                        .getOrDefault("")
                                } else ""
                            } else ""
                        }

                        val sources = mutableListOf<WebSource>()
                        baikeDef.await()?.let { sources += it }
                        sources += bingDef.await()
                        val deduped = sources.distinctBy { it.title }.take(5)
                        val weather = weatherDef.await()
                        Triple(deduped, weather, searchQuery)
                    }
                } ?: Triple(emptyList(), "", searchQuery)

            val (sources, weather, finalQuery) = result
            val today = SimpleDateFormat("yyyy年MM月dd日 EEEE", Locale.CHINA).format(Date())
            val ctx = buildString {
                if (weather.isNotBlank() || sources.isNotEmpty()) {
                    appendLine("[实时联网搜索参考 · 检索日期：$today · 关键词：$finalQuery]")
                    if (weather.isNotBlank()) {
                        appendLine("实时天气数据：$weather")
                    }
                    sources.forEachIndexed { idx, s ->
                        append("${idx + 1}. 【${s.source} · ${s.title}】")
                        if (s.snippet.isNotBlank()) append(s.snippet.take(160))
                        appendLine()
                    }
                    append(
                        "请结合以上实时联网检索结果直接回答主人，若涉及时间/票价/天气/最新动态请优先采用上述实时信息，并用清晰的 Markdown 分点、加粗关键信息呈现。"
                    )
                }
            }
            WebSearchBundle(
                query = finalQuery,
                sources = sources,
                weatherSummary = weather,
                promptContext = ctx,
            )
        }

    private fun searchBingChina(query: String): List<WebSource> {
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://cn.bing.com/search?q=$encoded&ensearch=0"
        val req =
            Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
                )
                .header("Accept-Language", "zh-CN,zh;q=0.9")
                .build()
        val html = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            resp.body?.string().orEmpty()
        }
        if (html.isBlank()) return emptyList()

        val blockRegex = Regex("""<li[^>]+class="[^"]*b_algo[^"]*"[\s\S]*?</li>""", RegexOption.IGNORE_CASE)
        val linkRegex = Regex("""<h2[^>]*>[\s\S]*?<a[^>]+href="([^"]+)"[^>]*>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
        val snippetRegex = Regex("""<p[^>]*>([\s\S]*?)</p>""", RegexOption.IGNORE_CASE)

        val out = mutableListOf<WebSource>()
        for (match in blockRegex.findAll(html)) {
            val block = match.value
            val lm = linkRegex.find(block) ?: continue
            val href = decodeHtml(lm.groupValues[1]).trim()
            val title = stripTags(lm.groupValues[2]).trim()
            if (title.length < 2 || !href.startsWith("http")) continue
            val snippet = snippetRegex.find(block)?.groupValues?.get(1)?.let { stripTags(it) }.orEmpty().trim()
            out +=
                WebSource(
                    title = title.take(64),
                    url = href,
                    snippet = snippet.take(180),
                    source = friendlyDomain(href),
                )
            if (out.size >= 5) break
        }
        return out
    }

    private fun extractEntityForBaike(query: String): String {
        val cleaned =
            query
                .replace(Regex("""(现在|今天|明天|最新|门票|预约|开放时间|亮灯时间|怎么去|攻略|好玩吗|推荐|怎么样|几点|关门|多少钱|天气|附近|有哪些|有什么|请问|帮我查一下|查一下|查询|的|吗|呢|呀|\?|？)"""), " ")
                .trim()
                .split(Regex("""\s+"""))
                .filter { it.length in 2..12 }
                .maxByOrNull { it.length }
                .orEmpty()
        return cleaned
    }

    private fun fetchBaiduBaike(entity: String): WebSource? {
        val encoded = URLEncoder.encode(entity, "UTF-8")
        val url = "https://baike.baidu.com/api/openapi/BaikeLemmaCardApi?scope=103&format=json&appid=379020&bk_key=$encoded&bk_length=400"
        val req =
            Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0")
                .build()
        val raw = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            resp.body?.string().orEmpty()
        }
        if (raw.isBlank() || !raw.startsWith("{")) return null
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return null
        val title = obj["title"]?.jsonPrimitive?.content?.trim().orEmpty()
        if (title.isBlank()) return null
        val desc = obj["desc"]?.jsonPrimitive?.content?.trim().orEmpty()
        val abs = obj["abstract"]?.jsonPrimitive?.content?.trim().orEmpty()
        val cardHighlights =
            (obj["card"] as? JsonArray)
                ?.mapNotNull { el ->
                    val c = el as? JsonObject ?: return@mapNotNull null
                    val k = c["name"]?.jsonPrimitive?.content?.trim().orEmpty()
                    val vArr = c["value"] as? JsonArray
                    val v = vArr?.firstOrNull()?.jsonPrimitive?.content?.let { stripTags(it) }.orEmpty().trim()
                    if (k in setOf("开放时间", "门票价格", "地理位置", "建议游玩时长", "适宜游玩季节", "景点级别") && v.isNotBlank()) {
                        "$k：$v"
                    } else null
                }
                ?.take(4)
                .orEmpty()
        val summary =
            listOfNotNull(
                abs.takeIf { it.isNotBlank() } ?: desc.takeIf { it.isNotBlank() },
                cardHighlights.takeIf { it.isNotEmpty() }?.joinToString("；"),
            ).joinToString(" | ")
        if (summary.isBlank()) return null
        val pageUrl = obj["url"]?.jsonPrimitive?.content?.takeIf { it.startsWith("http") }
            ?: "https://baike.baidu.com/item/$encoded"
        return WebSource(
            title = "$title · 百度百科",
            url = pageUrl,
            snippet = summary.take(200),
            source = "百度百科",
        )
    }

    private fun fetchOpenMeteoWeather(cityName: String, lat: Double, lng: Double): String {
        val url =
            "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lng" +
                "&current=temperature_2m,weather_code,wind_speed_10m" +
                "&daily=temperature_2m_max,temperature_2m_min,weather_code,precipitation_probability_max" +
                "&timezone=Asia%2FShanghai&forecast_days=3"
        val req = Request.Builder().url(url).build()
        val raw = http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return ""
            resp.body?.string().orEmpty()
        }
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return ""
        val cur = obj["current"]?.jsonObject
        val curTemp = cur?.get("temperature_2m")?.jsonPrimitive?.doubleOrNull
        val curCode = cur?.get("weather_code")?.jsonPrimitive?.intOrNull ?: -1
        val daily = obj["daily"]?.jsonObject
        val dates = daily?.get("time")?.jsonArray?.mapNotNull { it.jsonPrimitive.content } ?: emptyList()
        val highs = daily?.get("temperature_2m_max")?.jsonArray?.mapNotNull { it.jsonPrimitive.doubleOrNull } ?: emptyList()
        val lows = daily?.get("temperature_2m_min")?.jsonArray?.mapNotNull { it.jsonPrimitive.doubleOrNull } ?: emptyList()
        val codes = daily?.get("weather_code")?.jsonArray?.mapNotNull { it.jsonPrimitive.intOrNull } ?: emptyList()
        val rains = daily?.get("precipitation_probability_max")?.jsonArray?.mapNotNull { it.jsonPrimitive.intOrNull } ?: emptyList()

        val parts = mutableListOf<String>()
        if (curTemp != null) {
            parts += "${cityName}当前 ${"%.1f".format(curTemp)}°C，${wmoLabel(curCode)}"
        }
        dates.indices.take(3).forEach { i ->
            val d = dates[i]
            val lo = lows.getOrNull(i)?.toInt()
            val hi = highs.getOrNull(i)?.toInt()
            val w = wmoLabel(codes.getOrNull(i) ?: -1)
            val rain = rains.getOrNull(i)
            val rainStr = if (rain != null && rain >= 20) "，降水概率${rain}%" else ""
            if (lo != null && hi != null) {
                parts += "$d $w ${lo}~${hi}°C$rainStr"
            }
        }
        return parts.joinToString("；")
    }

    private fun wmoLabel(code: Int): String =
        when (code) {
            0 -> "晴"
            1, 2 -> "晴转多云"
            3 -> "阴"
            45, 48 -> "有雾"
            51, 53, 55 -> "毛毛雨"
            61, 63, 65 -> "小到中雨"
            71, 73, 75 -> "降雪"
            80, 81, 82 -> "阵雨"
            95, 96, 99 -> "雷阵雨"
            else -> "多云"
        }

    private fun friendlyDomain(url: String): String {
        val host = runCatching { Uri.parse(url).host.orEmpty().lowercase() }.getOrDefault("")
        return when {
            "baike.baidu" in host -> "百度百科"
            "zhihu" in host -> "知乎"
            "mafengwo" in host -> "马蜂窝"
            "ctrip" in host -> "携程"
            "xiaohongshu" in host -> "小红书"
            "dianping" in host -> "大众点评"
            "gov.cn" in host -> "官方发布"
            "weather" in host || "tq121" in host -> "天气预报"
            "bing" in host -> "必应搜索"
            host.isNotBlank() -> host.removePrefix("www.").substringBefore(".").take(12)
            else -> "网页"
        }
    }

    private fun stripTags(html: String): String =
        decodeHtml(html.replace(Regex("<[^>]+>"), " ").replace(Regex("""\s+"""), " ")).trim()

    private fun decodeHtml(s: String): String =
        s
            .replace("&nbsp;", " ")
            .replace("&ensp;", " ")
            .replace("&emsp;", " ")
            .replace("&#0183;", " · ")
            .replace("&#183;", " · ")
            .replace("&middot;", " · ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace(Regex("&#(\\d+);")) { m ->
                m.groupValues[1].toIntOrNull()?.toChar()?.toString() ?: " "
            }
}

@Composable
fun WebSourcesCard(
    sources: List<WebSource>,
    modifier: Modifier = Modifier,
) {
    if (sources.isEmpty()) return
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Wash)
                .border(0.8.dp, Hairline, RoundedCornerShape(12.dp)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(Icons.Rounded.Language, null, Modifier.size(14.dp), Pine)
            Label("已联网参考 ${sources.size} 条实时来源", 11, Pine, true, Modifier.weight(1f), lines = 1)
            Icon(
                if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                null,
                Modifier.size(16.dp),
                Pine,
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 10.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                sources.forEachIndexed { idx, src ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color.White)
                            .clickable {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(src.url)))
                                }
                            }
                            .padding(horizontal = 9.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(Mint),
                            contentAlignment = Alignment.Center,
                        ) {
                            Label("${idx + 1}", 10, Pine, true)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Label(src.title, 12, Ink, true, lines = 1)
                            Label(src.source, 10, Gray, lines = 1)
                        }
                        Icon(Icons.Rounded.OpenInNew, "打开来源", Modifier.size(13.dp), Gray)
                    }
                }
            }
        }
    }
}
