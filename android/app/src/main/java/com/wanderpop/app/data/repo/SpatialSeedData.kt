package com.wanderpop.app.data.repo

import com.wanderpop.app.data.model.EventType
import com.wanderpop.app.data.model.PlazaMapPin
import com.wanderpop.app.data.model.PostComment
import com.wanderpop.app.data.model.SampleStop
import com.wanderpop.app.data.model.SpotBucket
import kotlin.math.ln

/**
 * 覆盖全国 5 城、22 个地点桶、35 篇真实多帖的本地离线冷启动镜像数据（与后端 SQLite 种子完全一致）。
 * 当设备连接后端时，WanderPopRepository.refreshSpotsFromBackend() 会实时覆盖同步最新数据库状态。
 */
object SpatialSeedData {
    private fun post(
        id: String,
        spotId: String,
        city: String,
        district: String,
        shortName: String,
        cat: String,
        addr: String,
        bg: Long,
        accent: Long,
        lat: Double,
        lng: Double,
        author: String,
        title: String,
        body: String,
        imgs: List<String>,
        style: String,
        aiSum: String?,
        stops: List<SampleStop>,
        likes: Int,
        bms: Int,
        comments: List<PostComment> = emptyList()
    ) = PlazaMapPin(
        id = id,
        spotId = spotId,
        tripTitle = title,
        shortTitle = shortName,
        cityName = city,
        districtName = district,
        spotCategory = cat,
        addressHint = addr,
        cardBgHex = bg,
        cardAccentHex = accent,
        coverDrawableName = imgs.first().removePrefix("res:"),
        imageSources = imgs,
        landmarkEmoji = "📍",
        lat = lat,
        lng = lng,
        authorName = author,
        authorEmoji = "🧭",
        teammateEmojis = listOf("🧭"),
        styleTag = style,
        daysCount = 1,
        highlightNote = body,
        aiScanSummary = aiSum,
        likeCount = likes,
        bookmarkCount = bms,
        forkCount = (likes / 3).coerceAtLeast(12),
        comments = comments,
        sampleStops = stops
    )

    private fun bucket(
        id: String,
        city: String,
        district: String,
        name: String,
        shortName: String,
        cat: String,
        addr: String,
        lat: Double,
        lng: Double,
        bg: Long,
        accent: Long,
        cover: String,
        postsBuilder: (String, String, String, String, String, String, Long, Long, Double, Double) -> List<PlazaMapPin>
    ): SpotBucket {
        val posts = postsBuilder(id, city, district, shortName, cat, addr, bg, accent, lat, lng)
        val totalLikes = posts.sumOf { it.likeCount }
        val totalBms = posts.sumOf { it.bookmarkCount }
        val score = 2.0 * ln(1.0 + totalLikes) + 1.5 * ln(1.0 + totalBms) + 0.85 * posts.size
        return SpotBucket(
            id = id,
            cityName = city,
            districtName = district,
            name = name,
            shortName = shortName,
            category = cat,
            addressHint = addr,
            lat = lat,
            lng = lng,
            cardBgHex = bg,
            cardAccentHex = accent,
            coverKey = cover,
            heatScore = score,
            posts = posts
        )
    }

    fun seedSpotBuckets(): List<SpotBucket> = listOf(
        // ==================== 西安 · 大唐不夜城（10 处密集打卡点，含同地 4 帖 / 3 帖 / 2 帖与 3 处微圆点测试点） ====================
        bucket(
            "spt_xa_datang", "西安", "大唐不夜城", "大唐不夜城 · 盛唐密盒主街", "盛唐密盒主街",
            "必逛街区", "慈恩东路步行街中段", 34.2122, 108.9642, 0xFFFFECEA, 0xFFE04843, "spot_datang"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_dt_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "长安阿梨", "大唐不夜城 19:30 亮灯瞬间太震撼！",
                    "整条诗词灯廊亮灯那一刻真的像梦回大唐！沿着大唐不夜城步行街往南走，20:30 蹲一场盛唐密盒互动，两位老师接梗笑死人。",
                    listOf("res:spot_datang", "res:spot_changan12", "res:spot_furong"), "必逛街区",
                    "AI 已从正文中识别出 2 处具体打卡点",
                    listOf(
                        SampleStop(1, "大唐不夜城诗词灯廊", EventType.WALKING, 34.2122, 108.9642, "19:30", "唐风灯笼街夜景"),
                        SampleStop(1, "盛唐密盒演出舞台", EventType.PLAY, 34.2108, 108.9644, "20:30", "现场互动演艺")
                    ),
                    1280, 496,
                    listOf(
                        PostComment("pc1", "浪花阿哲", "20:30 那场密盒包袱最密，手机拍夜景记得拉低曝光！", "1小时前"),
                        PostComment("pc2", "桃子汽水", "已加入我和朋友周末的行程房啦～", "40分钟前")
                    )
                ),
                post(
                    "pst_dt_2", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "浪花阿哲", "夜拍攻略：手机拍不夜城不糊的 3 个机位",
                    "带了 35mm 定焦来扫街！人多的时候把机位抬高拍诗词吊灯，曝光往下拉 0.7 档，红金氛围感直接拉满。",
                    listOf("res:spot_datang", "res:spot_dayanta"), "拍照机位",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "大唐不夜城诗词吊灯中轴线", EventType.PLAY, 34.2122, 108.9642, "20:00", "仰拍避开人群")),
                    865, 340
                ),
                post(
                    "pst_dt_3", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "桃子汽水", "穿唐制汉服逛不夜城，被问爆的路线",
                    "从大雁塔南广场一路慢走到开元广场，沿街好多唐风文创雪糕和桂花酥，边吃边拍完全不累！",
                    listOf("res:spot_changan12", "res:spot_datang"), "必逛街区", null, emptyList(), 642, 215
                ),
                post(
                    "pst_dt_4", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "小熊漫游家", "和朋友夜逛长安的松弛感",
                    "晚风吹过鼓乐声响起的时候，忽然觉得和好朋友一起出来走走真是太棒的事。",
                    listOf("res:spot_datang"), "随手拍", null, emptyList(), 318, 92
                )
            )
        },

        bucket(
            "spt_xa_dayanta", "西安", "大唐不夜城", "大雁塔北广场 · 音乐喷泉", "大雁塔北广场",
            "景点打卡", "慈恩路与雁塔北路交汇", 34.2224, 108.9642, 0xFFFFF6E6, 0xFFD9821E, "spot_dayanta"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_dyt_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "长安阿梨", "大雁塔北广场蓝调时刻音乐喷泉",
                    "傍晚 19:00 蓝调时刻来大雁塔北广场看音乐喷泉真的太绝了！站在广场东侧阶梯上，古塔剪影配金色水幕完全没有遮挡。",
                    listOf("res:spot_dayanta", "res:spot_datang", "res:spot_rooftop"), "景点打卡",
                    "AI 已从正文中识别出 2 处具体打卡点",
                    listOf(
                        SampleStop(1, "大雁塔北广场音乐喷泉", EventType.PLAY, 34.2224, 108.9642, "19:00", "广场东侧阶梯最佳视角"),
                        SampleStop(1, "慈恩镇长安茶馆", EventType.RESTAURANT, 34.2202, 108.9658, "20:00", "歇脚喝桂花乌龙")
                    ),
                    924, 312,
                    listOf(PostComment("pc3", "桃子汽水", "喷泉 19:00 和 21:00 各有一场，提前 15 分钟占位最稳～", "25分钟前"))
                ),
                post(
                    "pst_dyt_2", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "糯米团子", "喷泉避坑时间表！亲测 21:00 场人最少",
                    "19:00 场挤得水泄不通，其实 21:00 最后一场视野开阔很多，还能拍到大雁塔全亮灯的倒影。",
                    listOf("res:spot_dayanta"), "景点打卡",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "大雁塔北广场 21:00 喷泉场", EventType.PLAY, 34.2224, 108.9642, "20:45", "提前15分钟占前排")),
                    512, 289
                ),
                post(
                    "pst_dyt_3", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "阿宇", "站在大雁塔脚下吹晚风",
                    "带爸妈和朋友一起来转了一圈，灯光打在千年砖塔上很有历史厚重感。",
                    listOf("res:spot_dayanta", "res:spot_furong"), "随手拍", null, emptyList(), 280, 64
                )
            )
        },

        bucket(
            "spt_xa_changan12", "西安", "大唐不夜城", "长安十二时辰主题街区", "长安十二时辰",
            "必逛街区", "曼蒂广场东侧主题街区", 34.2156, 108.9698, 0xFFF2EEFF, 0xFF6B5CE7, "spot_changan12"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_ca_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "桃子汽水", "长安十二时辰沉浸式逛吃半日",
                    "室内恒温还原唐风市集，负一楼霓裳羽衣舞和二楼回廊俯拍上元灯楼都超级出片，逛累了吃许鹤子胡饼配桂花冰酪。",
                    listOf("res:spot_changan12", "res:spot_datang", "res:spot_roujiamo"), "必逛街区",
                    "AI 已从正文中识别出 2 处具体打卡点",
                    listOf(
                        SampleStop(1, "长安十二时辰主题街区", EventType.PLAY, 34.2156, 108.9698, "14:30", "沉浸式唐风演出与任务"),
                        SampleStop(1, "许鹤子胡饼与冰酪摊", EventType.RESTAURANT, 34.2152, 108.9695, "16:30", "现烤胡饼配桂花冰酪")
                    ),
                    786, 264
                ),
                post(
                    "pst_ca_2", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "糯米团子", "二楼花灯回廊机位太像电影画面了",
                    "买完票直奔二楼东侧廊桥俯拍大厅霓裳舞，下午三点半那场演出灯光最绝！",
                    listOf("res:spot_changan12"), "拍照机位",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "长安十二时辰二楼廊桥", EventType.PLAY, 34.2156, 108.9698, "15:30", "俯拍大厅花灯与演出")),
                    490, 178
                ),
                post(
                    "pst_ca_3", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "辣妹小橘", "里面的唐风小吃居然不踩雷！",
                    "火晶柿子和水晶柿子饼一口爆汁，逛两小时刚好躲开下午太阳。",
                    listOf("res:spot_changan12", "res:spot_roujiamo"), "美食小巷", null, emptyList(), 356, 121
                )
            )
        },

        bucket(
            "spt_xa_rooftop", "西安", "大唐不夜城", "大悦城 4F 天台 · 悟空机位", "大悦城天台",
            "拍照机位", "慈恩西路西安大悦城4楼", 34.2176, 108.9588, 0xFFFEEEF5, 0xFFD64584, "spot_rooftop"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_jc_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "糯米团子", "大悦城 4F 天台免费拍悟空与大雁塔",
                    "从 3 号门直梯上 4 楼观景台，17:45 黄金日落时分能和悟空雕塑、大雁塔完美同框，楼下顺手买杯茶话弄。",
                    listOf("res:spot_rooftop", "res:spot_dayanta"), "拍照机位",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "西安大悦城 4F 悟空观景台", EventType.PLAY, 34.2176, 108.9588, "17:45", "免费拍大雁塔日落同框")),
                    1045, 408,
                    listOf(PostComment("pc4", "辣妹小橘", "3 号门直梯上 4 楼最快，日落前 20 分钟光线最柔！", "40分钟前"))
                ),
                post(
                    "pst_jc_2", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "辣妹小橘", "3 楼查特花园人更少！同样能拍到大雁塔",
                    "4 楼排队拍悟空的话可以先去 3 楼露台花园拍全身照，背景一样有大雁塔！",
                    listOf("res:spot_rooftop"), "拍照机位", null, emptyList(), 476, 165
                )
            )
        },

        bucket(
            "spt_xa_roujiamo", "西安", "大唐不夜城", "翠华路小巷 · 老米家肉夹馍", "翠华路肉夹馍",
            "美食小巷", "翠华南路老街转角食铺", 34.2116, 108.9574, 0xFFFFF1E4, 0xFFD66522, "spot_roujiamo"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_rjm_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "辣妹小橘", "翠华路小巷 20 年现烤酥皮肉夹馍",
                    "避开景区网红排队店！往西多走 5 分钟到翠华路老街转角，白吉馍外酥里嫩配一瓶冰峰和热丸子汤幸福感爆棚！",
                    listOf("res:spot_roujiamo", "res:spot_coffee"), "美食小巷",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "翠华路老米家腊汁肉夹馍", EventType.RESTAURANT, 34.2116, 108.9574, "12:15", "优质肉夹馍+冰峰+丸子汤")),
                    815, 342,
                    listOf(PostComment("pc5", "阿宇", "一定要点肥瘦相间的优质馍配一碗热丸子汤！", "3小时前"))
                ),
                post(
                    "pst_rjm_2", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "阿宇", "本地师傅强烈安利的碳水小馆",
                    "肥瘦相间的腊汁肉剁得超香，一定要趁刚出炉还烫手的时候咬第一口！",
                    listOf("res:spot_roujiamo"), "美食小巷", null, emptyList(), 392, 114
                )
            )
        },

        bucket(
            "spt_xa_furong", "西安", "大唐不夜城", "大唐芙蓉园 · 紫云楼湖畔", "紫云楼夜景",
            "拍照机位", "芙蓉西路御苑门内湖东", 34.2128, 108.9762, 0xFFE8F4FF, 0xFF2878DA, "spot_furong"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_fr_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "浪花阿哲", "大唐芙蓉园 · 紫云楼湖畔镜面倒影",
                    "从御苑门进大唐芙蓉园，20:00 走到紫云楼对面湖畔栈桥，平静湖面把金色楼阁完整倒映出来，手机 3 倍长焦直接封神。",
                    listOf("res:spot_furong", "res:spot_datang"), "拍照机位",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "大唐芙蓉园紫云楼湖畔栈桥", EventType.PLAY, 34.2128, 108.9762, "20:00", "拍金色宫殿水面倒影")),
                    673, 219
                ),
                post(
                    "pst_fr_2", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "长安阿梨", "御苑门顺时针环湖不走回头路",
                    "建议晚上 7 点入园，先看陆羽茶社夜景再去紫云楼看灯光秀，湖风吹着超惬意。",
                    listOf("res:spot_furong"), "景点打卡", null, emptyList(), 388, 105
                )
            )
        },

        bucket(
            "spt_xa_coffee", "西安", "大唐不夜城", "曲江书城旁 · 隐世庭院咖啡", "曲江隐世咖啡",
            "宝藏小店", "芙蓉南路曲江书城西巷", 34.2082, 108.9696, 0xFFE6F8F1, 0xFF1A966E, "spot_coffee"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_cf_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "松果酱", "在曲江拐角晒了一下午太阳",
                    "不想去人挤人的地方，下午窝在落地窗边听黑胶写手账，微风吹过院子里的银杏叶，整个人都被治愈到了。",
                    listOf("res:spot_coffee", "res:spot_rooftop"), "宝藏小店", null, emptyList(), 542, 148
                ),
                post(
                    "pst_cf_2", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "小熊漫游家", "曲江书城西巷的桂花 Dirty 太绝了",
                    "书城西侧拐角原木小院里的咖啡馆，点一杯长安桂花 Dirty 还能免费盖西安限定纪念章。",
                    listOf("res:spot_coffee"), "宝藏小店",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "曲江书城西巷庭院咖啡", EventType.RESTAURANT, 34.2082, 108.9696, "15:00", "桂花Dirty+免费集章")),
                    410, 132
                )
            )
        },

        // 紧邻主街的 3 个高密度小店（默认 zoom=14.5 自动降级为彩色微圆点，双指放大至 zoom=16 自动弹出完整卡片！）
        bucket(
            "spt_xa_budaoweng", "西安", "大唐不夜城", "开元广场 · 不倒翁小姐姐机位", "不倒翁广场",
            "拍照机位", "大唐不夜城南口开元广场", 34.2096, 108.9643, 0xFFFEEEF5, 0xFFD64584, "spot_datang"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_bdw_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "桃子汽水", "开元广场不倒翁小姐姐牵手攻略",
                    "每晚 19:30 第一场开演前 20 分钟去西侧栏杆第一排，眼神互动超温柔～",
                    listOf("res:spot_datang"), "拍照机位",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "开元广场不倒翁演出点", EventType.PLAY, 34.2096, 108.9643, "19:30", "提前20分钟占栏杆位")),
                    420, 130
                )
            )
        },

        bucket(
            "spt_xa_chahuanong", "西安", "大唐不夜城", "茶话弄 · 慈恩镇桂花引", "茶话弄慈恩店",
            "宝藏小店", "大雁塔南广场东侧街角", 34.2141, 108.9653, 0xFFE6F8F1, 0xFF1A966E, "spot_coffee"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_chn_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "松果酱", "茶话弄慈恩镇店 · 桂花引配夜景绝了",
                    "来西安必喝的第一杯奶茶！点微糖去冰桂花引，奶香和乌龙茶底很清爽。",
                    listOf("res:spot_coffee"), "宝藏小店",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "茶话弄慈恩镇店", EventType.RESTAURANT, 34.2141, 108.9653, "18:00", "招牌桂花引微糖去冰")),
                    365, 112
                )
            )
        },

        bucket(
            "spt_xa_museum", "西安", "大唐不夜城", "陕西历史博物馆 · 珍宝馆", "陕历博打卡",
            "景点打卡", "小寨东路91号", 34.2242, 108.9554, 0xFFFFF6E6, 0xFFD9821E, "spot_dayanta"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_mus_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "长安阿梨", "陕历博抢票与 2 小时精华路线",
                    "提前 3 天蹲点放票！进门先看何家村窖藏珍宝馆的镶金兽首玛瑙杯，太震撼了。",
                    listOf("res:spot_dayanta", "res:spot_changan12"), "景点打卡",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "陕西历史博物馆珍宝馆", EventType.PLAY, 34.2242, 108.9554, "09:30", "必看镶金兽首玛瑙杯")),
                    618, 240
                )
            )
        },

        // ==================== 西安 · 钟楼回民街片区（验证同城双商圈聚合） ====================
        bucket(
            "spt_xa_bell", "西安", "钟楼回民街", "开元商城 5F · 钟楼夜景露台", "钟楼露台机位",
            "拍照机位", "东大街开元商城五楼观景台", 34.2594, 108.9478, 0xFFE8F4FF, 0xFF2878DA, "spot_datang"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_bell_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "浪花阿哲", "开元商城 5 楼露台拍钟楼蓝调全景",
                    "免费机位！19:15 钟楼亮灯瞬间配晚霞，手机广角和长焦都能出大片。",
                    listOf("res:spot_datang", "res:spot_dayanta"), "拍照机位",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "开元商城5F观景露台", EventType.PLAY, 34.2594, 108.9478, "19:15", "免费拍钟楼全景机位")),
                    790, 310
                )
            )
        },

        bucket(
            "spt_xa_sajinqiao", "西安", "钟楼回民街", "洒金桥早市 · 甑糕与胡辣汤", "洒金桥碳水街",
            "美食小巷", "莲湖区洒金桥北段", 34.2682, 108.9385, 0xFFFFF1E4, 0xFFD66522, "spot_roujiamo"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_sjq_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "辣妹小橘", "早起冲洒金桥碳水早市！",
                    "胖子甑糕、马二酸汤水饺、肉丸胡辣汤一条街全搞定，本地烟火气拉满！",
                    listOf("res:spot_roujiamo"), "美食小巷",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "洒金桥早市美食街", EventType.RESTAURANT, 34.2682, 108.9385, "08:30", "甑糕+胡辣汤+酸汤水饺")),
                    685, 295
                )
            )
        },

        bucket(
            "spt_xa_citywall", "西安", "钟楼回民街", "永宁门城墙 · 落日环城骑行", "永宁门城墙",
            "必逛街区", "南门永宁门登城口", 34.2512, 108.9470, 0xFFFFECEA, 0xFFE04843, "spot_dayanta"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_cw_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "阿宇", "永宁门登城墙骑行追一场古城落日",
                    "17:00 从永宁门上城墙租双人单车往西骑，夕阳洒在灰砖垛口上超级浪漫。",
                    listOf("res:spot_dayanta"), "必逛街区",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "西安城墙永宁门段骑行", EventType.BICYCLE, 34.2512, 108.9470, "17:00", "落日城墙骑行")),
                    540, 180
                )
            )
        },

        // ==================== 成都（3 处地点 · 4 篇帖子） ====================
        bucket(
            "spt_cd_yulin", "成都", "玉林太古里", "玉林西路 · 独立插画与精酿巷", "玉林西路小店",
            "宝藏小店", "武侯区玉林西路", 30.6312, 104.0588, 0xFFE6F8F1, 0xFF1A966E, "cover_chengdu"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_cd_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "松果酱", "玉林西路好逛到停不下来的独立小店",
                    "一下午连逛了三家复古插画书店和黑胶咖啡馆，晚上顺路在街边喝杯精酿太松弛了。",
                    listOf("res:cover_chengdu", "res:spot_coffee"), "宝藏小店",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "玉林西路独立小店街", EventType.WALKING, 30.6312, 104.0588, "14:30", "复古插画店+社区咖啡")),
                    720, 260
                ),
                post(
                    "pst_cd_2", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "辣妹小橘", "玉林路巷子里的冷锅串串绝绝子",
                    "逛完小店直接拐进玉林东路吃冷锅串串，红油香而不燥，配冰粉超解辣！",
                    listOf("res:cover_chengdu"), "美食小巷", null, emptyList(), 430, 140
                )
            )
        },

        bucket(
            "spt_cd_panda", "成都", "熊猫基地", "大熊猫基地 6 号别墅看花花", "熊猫基地花花",
            "景点打卡", "成华区熊猫大道", 30.7330, 104.1450, 0xFFFFF6E6, 0xFFD9821E, "cover_chengdu"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_cd_3", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "桃子汽水", "早上 7:45 冲大熊猫基地南门看花花！",
                    "南门进坐观光车直奔 6 号别墅，花花啃笋的样子萌化了！",
                    listOf("res:cover_chengdu"), "景点打卡",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "大熊猫基地 6 号别墅", EventType.PLAY, 30.7330, 104.1450, "07:45", "早起看顶流花花")),
                    890, 320
                )
            )
        },

        bucket(
            "spt_cd_jianshe", "成都", "玉林太古里", "建设路小吃街 · 烤苕皮与冰粉", "建设路夜市",
            "美食小巷", "成华区建设巷", 30.6742, 104.1021, 0xFFFFF1E4, 0xFFD66522, "cover_chengdu"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_cd_4", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "辣妹小橘", "建设路夜市 50 块吃到扶墙出",
                    "烤苕皮加酸萝卜、奶油蛋烘糕、狼牙土豆，每样都闭眼冲！",
                    listOf("res:cover_chengdu"), "美食小巷",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "建设路小吃街", EventType.RESTAURANT, 30.6742, 104.1021, "18:00", "烤苕皮+蛋烘糕+冰粉")),
                    610, 230
                )
            )
        },

        // ==================== 大理（2 处地点 · 3 篇帖子） ====================
        bucket(
            "spt_dl_sbay", "大理", "洱海西岸", "磻溪村 S 弯 · 薄荷绿单车追日落", "洱海 S 弯骑行",
            "拍照机位", "洱海西岸生态廊道", 25.7640, 100.1725, 0xFFE8F4FF, 0xFF2878DA, "cover_dali"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_dl_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "桃子汽水", "磻溪村 S 弯租辆薄荷绿单车追日落",
                    "下午 5 点洱海西岸光线最温柔，海鸥就在头顶飞，随手一拍都是日系电影感！",
                    listOf("res:cover_dali"), "拍照机位",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "磻溪村 S 弯生态廊道", EventType.BICYCLE, 25.7640, 100.1725, "16:30", "骑行吹洱海晚风")),
                    950, 410
                ),
                post(
                    "pst_dl_2", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "阿宇", "避开 S 弯人潮的小众木栈道",
                    "顺着生态廊道往北多骑 800 米，基本没人，苍山倒影看得更清！",
                    listOf("res:cover_dali"), "拍照机位", null, emptyList(), 480, 195
                )
            )
        },

        bucket(
            "spt_dl_xizhou", "大理", "洱海西岸", "喜洲古镇 · 麦田咖啡与破酥粑粑", "喜洲麦田咖啡",
            "宝藏小店", "喜洲镇四方街麦田边", 25.8535, 100.1301, 0xFFFFF6E6, 0xFFD9821E, "cover_dali"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_dl_3", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "小熊漫游家", "喜洲麦田咖啡配现烤玫瑰破酥粑粑",
                    "坐在稻田边发呆看云卷云舒，大理真的让人不想回家。",
                    listOf("res:cover_dali", "res:spot_coffee"), "宝藏小店",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "喜洲古镇麦田咖啡", EventType.RESTAURANT, 25.8535, 100.1301, "10:00", "麦浪背景+现烤粑粑")),
                    710, 280
                )
            )
        },

        // ==================== 厦门（2 处地点 · 2 篇帖子） ====================
        bucket(
            "spt_xm_shapowei", "厦门", "沙坡尾环岛路", "沙坡尾艺术西区 · 避风坞咖啡", "沙坡尾避风坞",
            "必逛街区", "思明区大学路沙坡尾", 24.4388, 118.0865, 0xFFFFECEA, 0xFFE04843, "cover_xiamen"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_xm_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "桃子汽水", "沙坡尾避风坞拍双子塔彩色小楼",
                    "老渔港改造的文艺街区，边喝冰美式边看彩色骑楼和双子塔同框，超好逛！",
                    listOf("res:cover_xiamen"), "必逛街区",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "沙坡尾艺术西区", EventType.WALKING, 24.4388, 118.0865, "11:00", "避风坞与独立小店")),
                    680, 240
                )
            )
        },

        bucket(
            "spt_xm_huangcuo", "厦门", "沙坡尾环岛路", "黄厝沙滩 · 孤独的树橘子海", "黄厝橘子海",
            "拍照机位", "环岛南路黄厝海滩", 24.4420, 118.1592, 0xFFFFF1E4, 0xFFD66522, "cover_xiamen"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_xm_2", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "浪花阿哲", "黄厝海滩 17:15 等一场橘子海日落",
                    "沿着环岛路骑车到孤独的树，海面被晚霞染成橘金色太浪漫了。",
                    listOf("res:cover_xiamen"), "拍照机位",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "黄厝海滩孤独的树", EventType.PLAY, 24.4420, 118.1592, "17:15", "橘子海日落绝佳机位")),
                    740, 290
                )
            )
        },

        // ==================== 万宁（2 处地点 · 2 篇帖子） ====================
        bucket(
            "spt_wn_riyue", "万宁", "日月湾海岸", "日月湾 · 椰林公路与新手冲浪课", "日月湾冲浪",
            "景点打卡", "万宁日月湾海滨公路", 18.6221, 110.2035, 0xFFE6F8F1, 0xFF1A966E, "cover_wanning"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_wn_1", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "浪花阿哲", "日月湾新手 2 小时成功站板冲浪！",
                    "上午学冲浪，下午开敞篷车逛椰林海滨公路，晚上吃一锅酸辣开胃的糟粕醋！",
                    listOf("res:cover_wanning"), "景点打卡",
                    "AI 已从正文中识别出 1 处具体打卡点",
                    listOf(SampleStop(1, "日月湾新手冲浪体验", EventType.PLAY, 18.6221, 110.2035, "09:30", "教练一对一2小时站板")),
                    590, 215
                )
            )
        },

        bucket(
            "spt_wn_shimei", "万宁", "日月湾海岸", "石梅湾 · 凤凰九里海边书屋", "石梅湾海边书屋",
            "宝藏小店", "石梅湾旅游度假区", 18.6690, 110.2790, 0xFFE8F4FF, 0xFF2878DA, "cover_wanning"
        ) { sid, city, dist, sn, cat, addr, bg, ac, lat, lng ->
            listOf(
                post(
                    "pst_wn_2", sid, city, dist, sn, cat, addr, bg, ac, lat, lng,
                    "松果酱", "石梅湾海边书屋听海浪发呆",
                    "推开书屋后门就是白沙滩和清澈果冻海，太适合放空一下午。",
                    listOf("res:cover_wanning", "res:spot_coffee"), "宝藏小店", null, emptyList(), 435, 160
                )
            )
        }
    )
}
