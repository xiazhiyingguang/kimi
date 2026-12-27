package com.wanderpop.app.ui.buddy

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.*
import kotlinx.coroutines.delay

private object SearchHistoryStore {
    private const val PREFS = "wanderpop_poi_search_history"
    private const val KEY = "recent_queries_v1"

    fun load(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return raw.split("\u001F").map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(10)
    }

    fun record(context: Context, term: String): List<String> {
        val clean = term.trim()
        if (clean.isEmpty()) return load(context)
        val next = (listOf(clean) + load(context).filterNot { it == clean }).take(10)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY, next.joinToString("\u001F"))
            .apply()
        return next
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).apply()
    }
}

private val HotelKindRegex = Regex("酒店|民宿|客栈|宾馆|青旅|度假村|旅社|住宿|旅馆")
private val TransitKindRegex = Regex("机场|航站楼|火车站|高铁站|动车站|客运站|汽车站|码头|邮轮中心|渡口")

fun inferStopKind(poi: LbsPoi, explicitKind: String = ""): String {
    if (explicitKind == "hotel" || explicitKind == "transit") return explicitKind
    val text = "${poi.title} ${poi.category}"
    return when {
        TransitKindRegex.containsMatchIn(text) -> "transit"
        HotelKindRegex.containsMatchIn(text) -> "hotel"
        else -> ""
    }
}

fun haversineMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Int {
    val r = 6_371_000.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLng = Math.toRadians(lng2 - lng1)
    val a =
        sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2)
    return (2 * r * atan2(sqrt(a), sqrt(max(0.0, 1.0 - a)))).roundToInt()
}

fun formatDistanceMeters(meters: Int): String =
    when {
        meters < 1000 -> "${meters.coerceAtLeast(10)} m"
        meters < 100_000 -> String.format(java.util.Locale.US, "%.1f km", meters / 1000.0)
        else -> "${meters / 1000} km"
    }

data class HotSpotItem(
    val poi: LbsPoi,
    val highlight: String,
    val badgeTag: String,
    val isFood: Boolean = false,
    val isIndoor: Boolean = false,
)

private val CuratedHotSpotsByCity: Map<String, List<HotSpotItem>> =
    mapOf(
        "西安" to
            listOf(
                HotSpotItem(
                    LbsPoi("xa_dtbyc", "大唐不夜城", "曲江新区慈恩路46号", "西安", "雁塔区", "必去景点", 34.2128, 108.9642),
                    "夜晚亮灯后宛如梦回盛唐，音乐喷泉与沉浸街区演出免费看。",
                    "西安景点 top1",
                ),
                HotSpotItem(
                    LbsPoi("xa_dyt", "大雁塔", "慈恩路1号大慈恩寺内", "西安", "雁塔区", "必去景点", 34.2189, 108.9641),
                    "玄奘法师主持修建的唐代砖塔，北广场晚间还有大型音乐喷泉。",
                    "西安景点 top2",
                ),
                HotSpotItem(
                    LbsPoi("xa_slb", "陕西历史博物馆", "小寨东路91号", "西安", "雁塔区", "室内逛馆", 34.2241, 108.9554),
                    "馆藏37万件文物，镶金兽首玛瑙杯必看，记得提前线上约票。",
                    "西安景点 top3",
                    isIndoor = true,
                ),
                HotSpotItem(
                    LbsPoi("xa_zl", "西安钟楼", "东西南北四条大街交汇处", "西安", "碑林区", "必去景点", 34.2594, 108.9470),
                    "西安最繁华地标，开元商城观景台傍晚拍夜景同框绝佳。",
                    "西安景点 top4",
                ),
                HotSpotItem(
                    LbsPoi("xa_cw", "西安城墙·永宁门", "南大街2号", "西安", "碑林区", "必去景点", 34.2512, 108.9469),
                    "傍晚登城骑行吹风，从永宁门看夕阳落日与城内灯火。",
                    "西安景点 top5",
                ),
                HotSpotItem(
                    LbsPoi("xa_hmj", "洒金桥美食街", "莲湖区洒金桥", "西安", "莲湖区", "地道美食", 34.2678, 108.9369),
                    "本地人更常去的碳水天堂，肉丸胡辣汤、油茶麻花与牛肉夹馍一站吃齐。",
                    "西安美食 top1",
                    isFood = true,
                ),
                HotSpotItem(
                    LbsPoi("xa_bl", "碑林博物馆", "三学街15号", "西安", "碑林区", "室内逛馆", 34.2547, 108.9519),
                    "中国古代书法石刻艺术宝库，雨天或午后避晒极佳。",
                    "人文必逛",
                    isIndoor = true,
                ),
                HotSpotItem(
                    LbsPoi("xa_bmy", "秦始皇帝陵博物院(兵马俑)", "临潼区秦陵北路", "西安", "临潼区", "必去景点", 34.3841, 109.2785),
                    "世界第八大奇迹，距市区约40公里，建议预留半天并选打车或专线。",
                    "世界遗产",
                ),
            ),
        "厦门" to
            listOf(
                HotSpotItem(
                    LbsPoi("xm_gly", "鼓浪屿", "思明区鼓浪屿风景区", "厦门", "思明区", "必去景点", 24.4446, 118.0672),
                    "世界文化遗产琴岛，红砖万国建筑、转角巷弄与海边日光岩必打卡。",
                    "厦门景点 top1",
                ),
                HotSpotItem(
                    LbsPoi("xm_npt", "南普陀寺", "思明南路515号", "厦门", "思明区", "必去景点", 24.4419, 118.0972),
                    "千年闽南古刹，背靠五老峰，可免费领香并顺路品尝素饼。",
                    "厦门景点 top2",
                ),
                HotSpotItem(
                    LbsPoi("xm_spw", "沙坡尾艺术西区", "思明区大学路沙坡尾", "厦门", "思明区", "人气街区", 24.4394, 118.0865),
                    "老渔港避风坞变身文艺街区，集合独立咖啡馆、买手店与双子塔机位。",
                    "厦门景点 top3",
                ),
                HotSpotItem(
                    LbsPoi("xm_zwy", "厦门园林植物园", "思明区虎园路25号", "厦门", "思明区", "必去景点", 24.4494, 118.1003),
                    "多肉植物区与雨林世界定时喷雾仙气十足，西门进更省体力。",
                    "厦门景点 top4",
                ),
                HotSpotItem(
                    LbsPoi("xm_zca", "曾厝垵", "思明区环岛南路", "厦门", "思明区", "地道美食", 24.4264, 118.1243),
                    "海边文艺渔村，沙茶面、海蛎煎、土笋冻等闽南小吃应有尽有。",
                    "厦门美食 top1",
                    isFood = true,
                ),
                HotSpotItem(
                    LbsPoi("xm_bc", "白城沙滩·环岛路", "思明区环岛南路", "厦门", "思明区", "必去景点", 24.4316, 118.1045),
                    "沿着环岛路骑行吹海风，傍晚在白城沙滩看橘子海日落。",
                    "海景日落",
                ),
                HotSpotItem(
                    LbsPoi("xm_zsl", "中山路步行街", "思明区中山路", "厦门", "思明区", "地道美食", 24.4534, 118.0785),
                    "百年南洋骑楼老街，八市海鲜市场就在旁边，夜逛吃宵夜首选。",
                    "骑楼夜市",
                    isFood = true,
                ),
                HotSpotItem(
                    LbsPoi("xm_kjb", "厦门市博物馆", "思明区体育路95号", "厦门", "思明区", "室内逛馆", 24.4841, 118.1032),
                    "了解闽南与海洋文化的好去处，室内空调清凉适合午后避暑避雨。",
                    "室内逛馆",
                    isIndoor = true,
                ),
            ),
        "成都" to
            listOf(
                HotSpotItem(
                    LbsPoi("cd_xm", "成都大熊猫繁育研究基地", "成华区外北熊猫大道1375号", "成都", "成华区", "必去景点", 30.7336, 104.1459),
                    "建议早上 8:30 前入园看花花与干饭熊猫，午后熊猫大多睡觉。",
                    "成都景点 top1",
                ),
                HotSpotItem(
                    LbsPoi("cd_kzxz", "宽窄巷子", "青羊区长顺上街", "成都", "青羊区", "人气街区", 30.6637, 104.0531),
                    "清代老四合院街区，盖碗茶、采耳与川西民居氛围浓郁。",
                    "成都景点 top2",
                ),
                HotSpotItem(
                    LbsPoi("cd_whc", "武侯祠·锦里", "武侯区武侯祠大街231号", "成都", "武侯区", "必去景点", 30.6462, 104.0480),
                    "红墙竹影超出片，傍晚直接步入隔壁锦里古街看灯笼吃小吃。",
                    "成都景点 top3",
                ),
                HotSpotItem(
                    LbsPoi("cd_tgl", "太古里·春熙路", "锦江区中纱帽街8号", "成都", "锦江区", "人气街区", 30.6542, 104.0825),
                    "古刹大慈寺与潮流街区同框，爬墙熊猫与各类咖啡买手店云集。",
                    "成都景点 top4",
                ),
                HotSpotItem(
                    LbsPoi("cd_rmgy", "人民公园·鹤鸣茶社", "青羊区少城路12号", "成都", "青羊区", "地道美食", 30.6579, 104.0566),
                    "百年露天茶馆，点一杯碧潭飘雪坐竹椅发呆，体验地道成都慢生活。",
                    "本地必体验",
                    isFood = true,
                ),
                HotSpotItem(
                    LbsPoi("cd_cdbwg", "成都博物馆", "青羊区小河街1号", "成都", "青羊区", "室内逛馆", 30.6584, 104.0631),
                    "天府广场旁免费高口碑大馆，镇馆石犀与皮影戏展厅不容错过。",
                    "室内逛馆",
                    isIndoor = true,
                ),
            ),
        "大理" to
            listOf(
                HotSpotItem(
                    LbsPoi("dl_eh", "洱海生态廊道(磻溪S弯)", "大理市银桥镇磻溪村", "大理", "大理市", "必去景点", 25.7366, 100.1660),
                    "洱海西岸绝美骑行线，上午顺光看海鸥与苍山倒影最出片。",
                    "大理景点 top1",
                ),
                HotSpotItem(
                    LbsPoi("dl_gc", "大理古城", "大理市一塔路42号", "大理", "大理市", "人气街区", 25.6946, 100.1636),
                    "人民路与洋人街集结独立书店、民谣小酒馆与白族烤乳扇。",
                    "大理景点 top2",
                ),
                HotSpotItem(
                    LbsPoi("dl_xz", "喜洲古镇", "大理市喜洲镇", "大理", "大理市", "必去景点", 25.8548, 100.1304),
                    "四季变换的稻田与转角楼，现烤喜洲破酥粑粑趁热吃最香。",
                    "大理景点 top3",
                    isFood = true,
                ),
                HotSpotItem(
                    LbsPoi("dl_sl", "双廊古镇", "大理市双廊镇", "大理", "大理市", "必去景点", 25.9102, 100.1932),
                    "洱海东岸日落天花板，找一间临海咖啡馆静看苍山晚霞。",
                    "海景日落",
                ),
                HotSpotItem(
                    LbsPoi("dl_cst", "崇圣寺三塔", "大理市214国道西侧", "大理", "大理市", "必去景点", 25.7089, 100.1483),
                    "南诏大理国千年地标，三塔倒影公园拍苍山雪背景堪称经典。",
                    "人文地标",
                ),
            ),
        "杭州" to
            listOf(
                HotSpotItem(
                    LbsPoi("hz_xh", "西湖风景名胜区·断桥残雪", "西湖区北山街", "杭州", "西湖区", "必去景点", 30.2588, 120.1514),
                    "漫步白堤与孤山，清晨或傍晚微风最宜人，游船登三潭印月必体验。",
                    "杭州景点 top1",
                ),
                HotSpotItem(
                    LbsPoi("hz_lys", "灵隐寺·飞来峰", "西湖区法云弄1号", "杭州", "西湖区", "必去景点", 30.2408, 120.1014),
                    "千年江南禅院与宋元石刻造像，早去人少清幽，顺路逛法喜寺。",
                    "杭州景点 top2",
                ),
                HotSpotItem(
                    LbsPoi("hz_lft", "雷峰塔", "西湖区南山路15号", "杭州", "西湖区", "必去景点", 30.2312, 120.1486),
                    "登塔360度俯瞰整个西湖全景，傍晚看夕阳映照湖面绝美。",
                    "杭州景点 top3",
                ),
                HotSpotItem(
                    LbsPoi("hz_hfj", "河坊街·南宋御街", "上城区河坊街", "杭州", "上城区", "地道美食", 30.2414, 120.1683),
                    "老字号杭帮小吃与文创茶铺林立，晚上逛街吃定胜糕与葱包烩。",
                    "杭州美食 top1",
                    isFood = true,
                ),
                HotSpotItem(
                    LbsPoi("hz_zsb", "浙江省博物馆(之江馆)", "西湖区文景路", "杭州", "西湖区", "室内逛馆", 30.1538, 120.1021),
                    "十件镇馆之宝汇聚江南文脉，雨天看展好去处。",
                    "室内逛馆",
                    isIndoor = true,
                ),
            ),
        "重庆" to
            listOf(
                HotSpotItem(
                    LbsPoi("cq_hyd", "洪崖洞民俗风貌区", "渝中区嘉陵江滨江路88号", "重庆", "渝中区", "必去景点", 29.5625, 106.5790),
                    "19:30 亮灯后如千与千寻梦境，千厮门大桥上是最佳全景机位。",
                    "重庆景点 top1",
                ),
                HotSpotItem(
                    LbsPoi("cq_jfb", "解放碑步行街·八一好吃街", "渝中区邹容路", "重庆", "渝中区", "地道美食", 29.5572, 106.5770),
                    "山城核心商圈与夜市小吃聚合地，火锅、冰汤圆与烤脑花一站搞定。",
                    "重庆景点 top2",
                    isFood = true,
                ),
                HotSpotItem(
                    LbsPoi("cq_lzb", "李子坝轻轨穿楼", "渝中区李子坝正街", "重庆", "渝中区", "必去景点", 29.5542, 106.5382),
                    "8D 魔幻山城奇观，顺路往山上走就是鹅岭二厂文创园。",
                    "重庆景点 top3",
                ),
                HotSpotItem(
                    LbsPoi("cq_sbd", "山城步道", "渝中区中兴路", "重庆", "渝中区", "人气街区", 29.5529, 106.5666),
                    "悬崖栈道俯瞰长江与老居民楼，保留着最真实的重庆市井烟火。",
                    "Citywalk 必走",
                ),
                HotSpotItem(
                    LbsPoi("cq_sxbwg", "重庆中国三峡博物馆", "渝中区人民路236号", "重庆", "渝中区", "室内逛馆", 29.5629, 106.5515),
                    "对面就是人民大礼堂，室内空调充足，看懂巴渝与三峡历史。",
                    "室内逛馆",
                    isIndoor = true,
                ),
            ),
        "北京" to
            listOf(
                HotSpotItem(
                    LbsPoi("bj_gg", "故宫博物院", "东城区景山前街4号", "北京", "东城区", "必去景点", 39.9163, 116.3972),
                    "明清皇家宫殿建筑群，周一闭馆，务必提前7天预约门票。",
                    "北京景点 top1",
                ),
                HotSpotItem(
                    LbsPoi("bj_js", "景山公园", "西城区景山西街44号", "北京", "西城区", "必去景点", 39.9241, 116.3968),
                    "故宫神武门对面，10分钟登万春亭俯瞰紫禁城金色中轴线日落。",
                    "北京景点 top2",
                ),
                HotSpotItem(
                    LbsPoi("bj_tt", "天坛公园", "东城区天坛内东里7号", "北京", "东城区", "必去景点", 39.8822, 116.4066),
                    "祈年殿蓝瓦金顶庄严对称，联票可参观祈年殿、回音壁与圜丘。",
                    "北京景点 top3",
                ),
                HotSpotItem(
                    LbsPoi("bj_yhy", "颐和园", "海淀区新建宫门路19号", "北京", "海淀区", "必去景点", 39.9999, 116.2755),
                    "昆明湖泛舟与十七孔桥长廊，皇家园林代表作，建议安排半天。",
                    "北京景点 top4",
                ),
                HotSpotItem(
                    LbsPoi("bj_nlx", "什刹海·南锣鼓巷", "西城区地安门西大街", "北京", "西城区", "地道美食", 39.9403, 116.3886),
                    "老北京胡同风情与湖畔夜色，顺路吃铜锅涮肉与卤煮炸酱面。",
                    "胡同夜游",
                    isFood = true,
                ),
            ),
        "上海" to
            listOf(
                HotSpotItem(
                    LbsPoi("sh_wt", "外滩", "黄浦区中山东一路", "上海", "黄浦区", "必去景点", 31.2397, 121.4900),
                    "万国建筑博览群与陆家嘴天际线隔江对望，19:00 亮灯瞬间震撼。",
                    "上海景点 top1",
                ),
                HotSpotItem(
                    LbsPoi("sh_wk", "武康路·安福路", "徐汇区武康路", "上海", "徐汇区", "人气街区", 31.2063, 121.4368),
                    "武康大楼起步的梧桐区 Citywalk，买手店、话剧与精品咖啡密集。",
                    "上海景点 top2",
                ),
                HotSpotItem(
                    LbsPoi("sh_yy", "豫园·城隍庙", "黄浦区福佑路168号", "上海", "黄浦区", "地道美食", 31.2272, 121.4921),
                    "明代江南园林与九曲桥灯会，南翔小笼包与老街小吃聚集地。",
                    "上海景点 top3",
                    isFood = true,
                ),
                HotSpotItem(
                    LbsPoi("sh_bwg", "上海博物馆(东馆)", "浦东新区世纪大道1952号", "上海", "浦东新区", "室内逛馆", 31.2248, 121.5446),
                    "青铜器与书画展厅顶级配置，雨天和午后逛馆极佳。",
                    "室内逛馆",
                    isIndoor = true,
                ),
            ),
    )

fun curatedHotSpotsForCity(city: String, category: String = "all"): List<HotSpotItem> {
    val clean = city.cityName()
    val list = CuratedHotSpotsByCity[clean].orEmpty()
    return when (category) {
        "food" -> list.filter { it.isFood }
        "indoor" -> list.filter { it.isIndoor }
        "scenic" -> list.filter { !it.isFood && !it.isIndoor }
        else -> list
    }
}

private fun highlightMatchText(text: String, keyword: String, accent: Color) =
    buildAnnotatedString {
        val q = keyword.trim()
        if (q.isEmpty()) {
            append(text)
            return@buildAnnotatedString
        }
        var start = 0
        val lowerText = text.lowercase()
        val lowerQ = q.lowercase()
        while (start < text.length) {
            val idx = lowerText.indexOf(lowerQ, start)
            if (idx < 0) {
                append(text.substring(start))
                break
            }
            if (idx > start) append(text.substring(start, idx))
            withStyle(SpanStyle(color = accent, fontWeight = FontWeight.Bold)) {
                append(text.substring(idx, idx + q.length))
            }
            start = idx + q.length
        }
    }

/**
 * 圆周旅迹同款「热门地点推荐」多选底部弹窗：
 * - 按目的地城市实时拉取腾讯位置服务热门景点 + 精选头部城市高赞亮点
 * - 支持分类筛选（全部热门 / 必去景点 / 地道美食 / 室内逛馆）、右上角一键「全选/清空」、底部「添加地点（已选 N 个）」
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HotSpotsPickerSheet(
    city: String,
    alreadySelectedNames: Set<String>,
    anchorLat: Double? = null,
    anchorLng: Double? = null,
    targetDayOptions: List<String> = emptyList(),
    selectedTargetDayIndex: Int = 0,
    onTargetDayIndexChange: ((Int) -> Unit)? = null,
    onDismiss: () -> Unit,
    onConfirmAdd: (List<PlanStop>) -> Unit,
) {
    val cleanCity = city.cityName().ifBlank { "西安" }
    val categories = remember { listOf("all" to "全部热门", "scenic" to "必去景点", "food" to "地道美食", "indoor" to "室内逛馆") }
    var activeCat by remember { mutableStateOf("all") }
    var remoteItems by remember { mutableStateOf<List<HotSpotItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var pickedKeys by remember { mutableStateOf(setOf<String>()) }

    LaunchedEffect(cleanCity, activeCat) {
        loading = true
        val fetched =
            SupabaseStore.fetchCityHotSpots(
                    city = cleanCity,
                    category = activeCat,
                    limit = 12,
                    lat = anchorLat,
                    lng = anchorLng,
                )
                .getOrNull()
                .orEmpty()
        remoteItems =
            fetched.mapIndexed { idx, poi ->
                val catText = poi.category.ifBlank { "热门地点" }
                val desc =
                    listOf(poi.district, poi.address)
                        .filter { it.isNotBlank() }
                        .distinct()
                        .joinToString(" · ")
                        .ifBlank { "${cleanCity}高人气打卡地" }
                HotSpotItem(
                    poi = poi,
                    highlight = desc,
                    badgeTag = if (idx < 5) "${cleanCity}推荐 #${idx + 1}" else catText,
                    isFood = activeCat == "food" || catText.contains("美食") || catText.contains("餐饮"),
                    isIndoor = activeCat == "indoor" || catText.contains("博物") || catText.contains("展馆"),
                )
            }
        loading = false
    }

    val displayItems =
        remember(cleanCity, activeCat, remoteItems) {
            val curated = curatedHotSpotsForCity(cleanCity, activeCat)
            val seen = mutableSetOf<String>()
            val merged = mutableListOf<HotSpotItem>()
            (curated + remoteItems).forEach { item ->
                val key = item.poi.title.replace(Regex("[\\s·\\-()（）]"), "")
                if (seen.add(key)) merged.add(item)
            }
            merged
        }

    val selectableItems =
        remember(displayItems, alreadySelectedNames) {
            displayItems.filter { it.poi.title !in alreadySelectedNames }
        }
    val allSelected = selectableItems.isNotEmpty() && selectableItems.all { it.poi.title in pickedKeys }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth().fillMaxHeight(0.84f).padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Label("热门地点推荐", 21, Ink, true)
                    Label("${cleanCity}高口碑打卡地 · 勾选后一键加入行程", 12, Gray)
                }
                if (targetDayOptions.isNotEmpty() && onTargetDayIndexChange != null) {
                    TargetDayDropdownPill(
                        options = targetDayOptions,
                        selectedIndex = selectedTargetDayIndex,
                        onSelect = onTargetDayIndexChange,
                    )
                }
                TextButton(
                    enabled = selectableItems.isNotEmpty(),
                    onClick = {
                        pickedKeys =
                            if (allSelected) emptySet()
                            else selectableItems.map { it.poi.title }.toSet()
                    },
                ) {
                    Text(
                        if (allSelected) "取消全选" else "全选",
                        color = Pine,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                categories.forEach { (key, label) ->
                    val active = key == activeCat
                    Box(
                        Modifier.clip(CircleShape)
                            .background(if (active) Pine else Wash)
                            .clickable { activeCat = key }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Label(label, 13, if (active) Color.White else Ink, active)
                    }
                }
            }

            if (loading && displayItems.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = Pine, strokeWidth = 2.dp)
                        Label("正在获取${cleanCity}热门地点…", 13, Gray)
                    }
                }
            } else {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 12.dp),
                ) {
                    itemsIndexed(displayItems, key = { idx, it -> "${it.poi.id}_${it.poi.title}_$idx" }) { idx, item ->
                        val alreadyIn = item.poi.title in alreadySelectedNames
                        val checked = alreadyIn || item.poi.title in pickedKeys
                        val distText =
                            item.poi.distanceMeters?.let { formatDistanceMeters(it) }
                                ?: if (anchorLat != null && anchorLng != null) {
                                    formatDistanceMeters(haversineMeters(anchorLat, anchorLng, item.poi.lat, item.poi.lng))
                                } else null

                        Row(
                            Modifier.fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (checked && !alreadyIn) Mint.copy(.42f) else Color.White)
                                .border(
                                    1.dp,
                                    if (checked && !alreadyIn) Pine.copy(.35f) else Hairline,
                                    RoundedCornerShape(16.dp),
                                )
                                .clickable(enabled = !alreadyIn) {
                                    pickedKeys =
                                        if (item.poi.title in pickedKeys) pickedKeys - item.poi.title
                                        else pickedKeys + item.poi.title
                                }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            // Visual rank tile
                            Box(
                                Modifier.size(60.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        when {
                                            item.isFood -> Peach
                                            item.isIndoor -> Sky
                                            else -> Mint
                                        }
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    when {
                                        item.isFood -> Icons.Rounded.Restaurant
                                        item.isIndoor -> Icons.Rounded.Museum
                                        else -> Icons.Rounded.Landscape
                                    },
                                    null,
                                    Modifier.size(26.dp),
                                    Pine,
                                )
                            }

                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Label(item.poi.title, 16, Ink, true, lines = 1)
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        Modifier.clip(RoundedCornerShape(6.dp))
                                            .background(if (idx < 4) Color(0xfffff2d6) else Wash)
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Label(
                                            item.badgeTag,
                                            11,
                                            if (idx < 4) Color(0xff9c6300) else Gray,
                                            true,
                                            lines = 1,
                                        )
                                    }
                                    if (distText != null) {
                                        Box(
                                            Modifier.clip(RoundedCornerShape(6.dp))
                                                .background(Wash)
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Label(distText, 11, Gray, lines = 1)
                                        }
                                    }
                                    if (alreadyIn) {
                                        Label("已加入", 11, Pine, true)
                                    }
                                }
                                Label(item.highlight, 12, Gray, lines = 2)
                            }

                            // Circular Multi-select Radio/Check (exact Screenshot 4!)
                            Box(
                                Modifier.size(26.dp)
                                    .clip(CircleShape)
                                    .background(if (checked) Pine else Color.Transparent)
                                    .border(
                                        width = if (checked) 0.dp else 1.5.dp,
                                        color = if (checked) Color.Transparent else Color(0xffc9cbc6),
                                        shape = CircleShape,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (checked) {
                                    Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), Color.White)
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Sticky Confirm Pill
            Row(
                Modifier.fillMaxWidth().padding(bottom = 18.dp, top = 4.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                val chosenCount = pickedKeys.size
                Action(
                    if (chosenCount > 0) "添加地点（已选 $chosenCount 个）" else "请勾选想去的地点",
                    Modifier.fillMaxWidth(),
                    if (chosenCount > 0) Pine else Fog,
                ) {
                    if (chosenCount == 0) return@Action
                    val selectedStops =
                        displayItems
                            .filter { it.poi.title in pickedKeys }
                            .map { item ->
                                item.poi.asTripStop(cleanCity).copy(
                                    isMeal = item.isFood,
                                    isIndoor = item.isIndoor,
                                    tip = item.highlight.take(36),
                                )
                            }
                    onConfirmAdd(selectedStops)
                    onDismiss()
                }
            }
        }
    }
}

/**
 * 同城锁定实时地点搜索面板（底部抽屉式，对标圆周旅迹图 6 & 图 8）：
 * - 默认严格锁定在 cityHint 同城（region_fix=1），支持一键切换「全国」
 * - 打开自动聚焦拉起键盘 + 持久化搜索历史记录（一键回填 / 清空）
 * - 支持区分「景点 / 添加住宿 / 添加交通」类型，空输入时按所选类型拉取当前城市真实推荐（绝不串入西安默认样例！）
 * - 支持在行程详情内下拉切换「添加至 12.29 周二 / 待计划池」
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PoiSearchDialog(
    cityHint: String,
    userLat: Double? = null,
    userLng: Double? = null,
    title: String = "搜索地点",
    targetDayLabel: String = "",
    targetDayOptions: List<String> = emptyList(),
    selectedTargetDayIndex: Int = 0,
    onTargetDayIndexChange: ((Int) -> Unit)? = null,
    showKindShortcuts: Boolean = false,
    autoFocus: Boolean = true,
    onOpenHotSpots: (() -> Unit)? = null,
    onOpenSaved: (() -> Unit)? = null,
    onOpenCustom: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    onSelectWithKind: ((LbsPoi, String) -> Unit)? = null,
    onSelect: (LbsPoi) -> Unit = {},
) {
    val context = LocalContext.current
    val cleanCity = cityHint.cityName()
    val focusRequester = remember { FocusRequester() }
    var query by remember { mutableStateOf("") }
    var strictCity by remember(cleanCity) { mutableStateOf(cleanCity.isNotBlank()) }
    var activeKind by remember { mutableStateOf("") } // ""=普通景点/美食, "hotel"=住宿, "transit"=交通枢纽
    var recentQueries by remember { mutableStateOf(SearchHistoryStore.load(context)) }
    var searching by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<LbsPoi>>(emptyList()) }
    var cityDefaults by remember(cleanCity) {
        mutableStateOf(curatedHotSpotsForCity(cleanCity, "all").map { it.poi })
    }
    var loadingDefaults by remember { mutableStateOf(false) }

    fun deliverSelection(poi: LbsPoi) {
        val termToSave = query.trim().ifBlank { poi.title }
        recentQueries = SearchHistoryStore.record(context, termToSave)
        val resolvedKind = inferStopKind(poi, activeKind)
        if (onSelectWithKind != null) onSelectWithKind(poi, resolvedKind)
        else onSelect(poi)
        onDismiss()
    }

    // Auto-focus search box and raise IME smoothly when sheet opens (B1)
    LaunchedEffect(Unit) {
        if (autoFocus) {
            delay(220)
            runCatching { focusRequester.requestFocus() }
        }
    }

    // Fetch live defaults for the target city & activeKind when query is empty (ZERO Xi'an leak!)
    LaunchedEffect(cleanCity, activeKind) {
        if (cleanCity.isBlank()) return@LaunchedEffect
        loadingDefaults = true
        cityDefaults =
            when (activeKind) {
                "hotel" ->
                    SupabaseStore.searchPois("酒店", cleanCity, strictCity = true).getOrNull().orEmpty()
                "transit" -> {
                    val stations =
                        SupabaseStore.searchPois("火车站", cleanCity, strictCity = true).getOrNull().orEmpty()
                    val airports =
                        SupabaseStore.searchPois("机场", cleanCity, strictCity = true).getOrNull().orEmpty()
                    (airports.take(4) + stations.take(8))
                        .distinctBy { it.title.replace(Regex("[\\s·\\-()（）]"), "") }
                }
                else -> {
                    val live =
                        SupabaseStore.fetchCityHotSpots(cleanCity, "all", limit = 10, lat = userLat, lng = userLng)
                            .getOrNull()
                            .orEmpty()
                    val curated = curatedHotSpotsForCity(cleanCity, "all").map { it.poi }
                    (curated + live).distinctBy { it.title.replace(Regex("[\\s·\\-()（）]"), "") }
                }
            }
        loadingDefaults = false
    }

    LaunchedEffect(query, cleanCity, strictCity, activeKind) {
        val q = query.trim()
        if (q.isEmpty()) {
            results = emptyList()
            error = ""
            searching = false
            return@LaunchedEffect
        }
        delay(220)
        searching = true
        error = ""
        val effectiveQuery =
            when {
                activeKind == "hotel" && !HotelKindRegex.containsMatchIn(q) -> "$q 酒店"
                else -> q
            }
        SupabaseStore.searchPois(
                keyword = effectiveQuery,
                city = if (strictCity) cleanCity else "",
                lat = if (strictCity) null else userLat,
                lng = if (strictCity) null else userLng,
                strictCity = strictCity,
            )
            .onSuccess { results = it }
            .onFailure { err ->
                error = err.message?.takeIf { !it.contains("coroutine", ignoreCase = true) } ?: "暂时无法检索，请重试"
            }
        searching = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .fillMaxHeight(0.86f)
                .imePadding()
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Top bar: City scope switcher (仅看当前城市 / 全国) + Target Day Dropdown + Close
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (cleanCity.isNotBlank()) {
                    Row(
                        Modifier.clip(CircleShape).background(Wash).padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Box(
                            Modifier.clip(CircleShape)
                                .background(if (strictCity) Color.White else Color.Transparent)
                                .clickable { strictCity = true }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Label("仅看$cleanCity", 12, if (strictCity) Pine else Gray, strictCity)
                        }
                        Box(
                            Modifier.clip(CircleShape)
                                .background(if (!strictCity) Color.White else Color.Transparent)
                                .clickable { strictCity = false }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Label("全国", 12, if (!strictCity) Pine else Gray, !strictCity)
                        }
                    }
                } else {
                    Label(title, 16, Ink, true)
                }
                if (targetDayOptions.isNotEmpty() && onTargetDayIndexChange != null) {
                    TargetDayDropdownPill(
                        options = targetDayOptions,
                        selectedIndex = selectedTargetDayIndex,
                        onSelect = onTargetDayIndexChange,
                    )
                } else if (targetDayLabel.isNotBlank()) {
                    Tag("添加至 $targetDayLabel", Mint, Pine)
                }
                Spacer(Modifier.weight(1f))
                IconButton(onDismiss, Modifier.size(36.dp)) {
                    Icon(Icons.Rounded.Close, "关闭", tint = Gray)
                }
            }

            // Quick Action Pills (exact Screenshot 6: 热门批量选 / 添加住宿 / 添加交通 / 从收藏夹 / 自定义打点!)
            if (showKindShortcuts || onOpenHotSpots != null || onOpenSaved != null || onOpenCustom != null) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (onOpenHotSpots != null) {
                        QuickSearchChip("热门批量选", Icons.Rounded.LocalFireDepartment, Mint, false) {
                            onDismiss()
                            onOpenHotSpots()
                        }
                    }
                    if (showKindShortcuts) {
                        QuickSearchChip(
                            "添加住宿",
                            Icons.Rounded.Hotel,
                            if (activeKind == "hotel") Pine else Sky,
                            activeKind == "hotel",
                        ) {
                            activeKind = if (activeKind == "hotel") "" else "hotel"
                        }
                        QuickSearchChip(
                            "添加交通",
                            Icons.Rounded.Train,
                            if (activeKind == "transit") Pine else Color(0xffeee9ff),
                            activeKind == "transit",
                        ) {
                            activeKind = if (activeKind == "transit") "" else "transit"
                        }
                    }
                    if (onOpenSaved != null) {
                        QuickSearchChip("从收藏夹", Icons.Rounded.Bookmark, Wash, false) {
                            onDismiss()
                            onOpenSaved()
                        }
                    }
                    if (onOpenCustom != null) {
                        QuickSearchChip("自定义打点", Icons.Rounded.EditLocationAlt, Peach, false) {
                            onDismiss()
                            onOpenCustom()
                        }
                    }
                }
            }

            // Clean Pill Search Field with Auto-Focus!
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                leadingIcon = {
                    Icon(
                        when (activeKind) {
                            "hotel" -> Icons.Rounded.Hotel
                            "transit" -> Icons.Rounded.Train
                            else -> Icons.Rounded.Search
                        },
                        null,
                        tint = Pine,
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Cancel, "清空", tint = Gray, modifier = Modifier.size(18.dp))
                        }
                    }
                },
                placeholder = {
                    Text(
                        when {
                            activeKind == "hotel" && cleanCity.isNotBlank() -> "搜索${cleanCity}酒店、民宿或商圈…"
                            activeKind == "transit" && cleanCity.isNotBlank() -> "搜索${cleanCity}机场、高铁站、码头…"
                            strictCity && cleanCity.isNotBlank() -> "搜索${cleanCity}景点、餐厅、酒店…"
                            else -> "搜索全国景点、商圈或具体地址…"
                        },
                        color = Gray,
                        fontSize = 14.sp,
                    )
                },
                shape = RoundedCornerShape(16.dp),
                singleLine = true,
            )

            if (searching) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(14.dp), color = Pine, strokeWidth = 2.dp)
                    Label(
                        if (strictCity && cleanCity.isNotBlank()) "正在${cleanCity}同城检索…" else "正在检索全国地点…",
                        12,
                        Pine,
                        true,
                    )
                }
            } else if (error.isNotBlank()) {
                Label(error, 12, Red)
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                contentPadding = PaddingValues(bottom = 20.dp),
            ) {
                if (query.trim().isNotEmpty()) {
                    if (results.isNotEmpty()) {
                        itemsIndexed(results, key = { idx, it -> "${it.id}_${it.lat}_$idx" }) { _, poi ->
                            PoiResultRow(
                                poi = poi,
                                highlightQuery = query.trim(),
                                inferredKind = inferStopKind(poi, activeKind),
                            ) {
                                deliverSelection(poi)
                            }
                            HorizontalDivider(color = Hairline)
                        }
                    } else if (!searching && error.isBlank()) {
                        item {
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Label(
                                    if (strictCity && cleanCity.isNotBlank()) "在${cleanCity}未找到「${query.trim()}」"
                                    else "没有找到相关地点",
                                    14,
                                    Gray,
                                )
                                if (strictCity && cleanCity.isNotBlank()) {
                                    Action("改为全国搜索", bg = Wash) { strictCity = false }
                                }
                            }
                        }
                    }
                } else {
                    // Recent Search History Chips (B1)
                    if (recentQueries.isNotEmpty()) {
                        item(key = "recent_history") {
                            Column(
                                Modifier.fillMaxWidth().padding(bottom = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Label("最近搜索", 12, Gray, true, Modifier.weight(1f))
                                    Label(
                                        "清空",
                                        12,
                                        Gray,
                                        modifier =
                                            Modifier.clickable {
                                                SearchHistoryStore.clear(context)
                                                recentQueries = emptyList()
                                            }.padding(horizontal = 4.dp, vertical = 2.dp),
                                    )
                                }
                                Row(
                                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    recentQueries.forEach { term ->
                                        Box(
                                            Modifier.clip(CircleShape)
                                                .background(Wash)
                                                .clickable { query = term }
                                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Label(term, 12, Ink, lines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "defaults_header") {
                        Row(
                            Modifier.fillMaxWidth().padding(bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val headerTitle =
                                when {
                                    activeKind == "hotel" && cleanCity.isNotBlank() -> "${cleanCity}热门住宿参考"
                                    activeKind == "transit" && cleanCity.isNotBlank() -> "${cleanCity}机场 / 高铁站"
                                    cleanCity.isNotBlank() -> "${cleanCity}热门推荐"
                                    else -> "热门地点"
                                }
                            Label(headerTitle, 13, Gray, true, Modifier.weight(1f))
                            if (loadingDefaults) Label("更新中…", 11, Pine)
                        }
                    }
                    if (cityDefaults.isNotEmpty()) {
                        itemsIndexed(cityDefaults, key = { idx, it -> "def_${activeKind}_${it.id}_${it.title}_$idx" }) { _, poi ->
                            PoiResultRow(
                                poi = poi,
                                highlightQuery = "",
                                inferredKind = inferStopKind(poi, activeKind),
                            ) {
                                deliverSelection(poi)
                            }
                            HorizontalDivider(color = Hairline)
                        }
                    } else if (!loadingDefaults) {
                        item {
                            Label(
                                "直接输入景点、餐厅、酒店或车站名称即可精准搜索",
                                13,
                                Gray,
                                modifier = Modifier.padding(vertical = 12.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TargetDayDropdownPill(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val safeIdx = selectedIndex.coerceIn(0, (options.size - 1).coerceAtLeast(0))
    val currentLabel = options.getOrElse(safeIdx) { "第 1 天" }
    Box {
        Row(
            Modifier.clip(CircleShape)
                .background(Mint)
                .clickable { open = true }
                .padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Label("添加至 $currentLabel", 12, Pine, true, lines = 1)
            Icon(Icons.Rounded.KeyboardArrowDown, "切换目标天", Modifier.size(16.dp), Pine)
        }
        DropdownMenu(open, { open = false }) {
            options.forEachIndexed { idx, label ->
                DropdownMenuItem(
                    text = {
                        Text(
                            label,
                            color = if (idx == safeIdx) Pine else Ink,
                            fontWeight = if (idx == safeIdx) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        open = false
                        onSelect(idx)
                    },
                )
            }
        }
    }
}

@Composable
private fun QuickSearchChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    bg: Color,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        Modifier.clip(RoundedCornerShape(14.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, Modifier.size(16.dp), if (active) Color.White else Pine)
        Label(label, 12, if (active) Color.White else Ink, true, lines = 1)
    }
}

@Composable
private fun PoiResultRow(
    poi: LbsPoi,
    highlightQuery: String,
    inferredKind: String = "",
    onClick: (LbsPoi) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .clickable { onClick(poi) }
            .padding(vertical = 12.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            when (inferredKind) {
                "hotel" -> Icons.Rounded.Hotel
                "transit" -> Icons.Rounded.Train
                else -> Icons.Rounded.Place
            },
            null,
            Modifier.size(19.dp),
            Pine,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = highlightMatchText(poi.title, highlightQuery, Pine),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (inferredKind == "hotel") Tag("住宿", Sky, Color(0xff1e6091))
                else if (inferredKind == "transit") Tag("交通", Color(0xffeee9ff), Color(0xff5b35b5))
            }
            val catPrefix = poi.category.substringBefore(":").takeIf { it.isNotBlank() }
            val addrText =
                listOf(poi.city, poi.district, poi.address)
                    .filter { it.isNotBlank() }
                    .distinct()
                    .joinToString(" · ")
            val sub = listOfNotNull(catPrefix, addrText.takeIf { it.isNotBlank() }).joinToString(" | ")
            if (sub.isNotBlank()) Label(sub, 12, Gray, lines = 1)
        }
        poi.distanceMeters?.let { d ->
            Label(formatDistanceMeters(d), 12, Gray)
        }
    }
}
