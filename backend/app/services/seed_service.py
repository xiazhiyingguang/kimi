from __future__ import annotations

import json
from sqlalchemy import func, select
from sqlalchemy.orm import Session

from app.core.security import hash_password
from app.api.spots import encode_geohash
from app.models.entities import (
    CandidatePoi,
    ChatMessage,
    ChatRoom,
    ChatRoomMember,
    ChecklistItem,
    Comment,
    Footprint,
    LedgerExpense,
    PlaceCollection,
    PlaceCollectionItem,
    PoiVote,
    Post,
    PostComment,
    Spot,
    StampCollect,
    Trip,
    TripEvent,
    TripMember,
    User,
    UserFollow,
)


def _seed_extra_users_and_chats(db: Session) -> None:
    """保证 8 位真实演示账号与微信式私聊/群聊会话均已入库（幂等）"""
    pwd = hash_password("password123")
    extra_users = [
        User(
            id="usr_ali",
            username="ali",
            password_hash=pwd,
            nickname="长安阿梨",
            avatar_emoji="🏮",
            bio="西安本地土著，带你逛遍曲江隐世小店与碳水小巷",
            home_city="西安",
            home_lat=34.2128,
            home_lng=108.9642,
            travel_taste_json=json.dumps(["美食寻味", "街头觅食", "拍照机位"], ensure_ascii=False),
        ),
        User(
            id="usr_azhe",
            username="azhe",
            password_hash=pwd,
            nickname="浪花阿哲",
            avatar_emoji="🏄",
            bio="万宁冲浪教练 & 城市夜拍爱好者",
            home_city="西安",
            home_lat=34.2165,
            home_lng=108.9602,
            travel_taste_json=json.dumps(["海岛放空", "自驾公路"], ensure_ascii=False),
        ),
        User(
            id="usr_songguo",
            username="songguo",
            password_hash=pwd,
            nickname="松果酱",
            avatar_emoji="🐿️",
            bio="独立书店与胶片摄影收集狂",
            home_city="成都",
            home_lat=30.6586,
            home_lng=104.0648,
            travel_taste_json=json.dumps(["胶片手账", "自然徒步"], ensure_ascii=False),
        ),
        User(
            id="usr_juzi",
            username="juzi",
            password_hash=pwd,
            nickname="辣妹小橘",
            avatar_emoji="🍊",
            bio="哪有好吃的串串和肉夹馍哪就有我",
            home_city="成都",
            home_lat=30.6586,
            home_lng=104.0648,
            travel_taste_json=json.dumps(["街头觅食", "特种兵"], ensure_ascii=False),
        ),
    ]
    for u in extra_users:
        if not db.get(User, u.id):
            db.add(u)
    db.flush()

    # 为 8 位真实用户补充各自的足迹城市数据（幂等）
    extra_footprints = [
        ("usr_ali", "西安", "🏮", 34.2128, 108.9642, 12),
        ("usr_ali", "成都", "🐼", 30.6586, 104.0648, 3),
        ("usr_ali", "大理", "⛵", 25.7145, 100.1932, 2),
        ("usr_peach", "杭州", "🌿", 30.2741, 120.1551, 8),
        ("usr_peach", "西安", "🏮", 34.2128, 108.9642, 2),
        ("usr_fox", "上海", "🌆", 31.2304, 121.4737, 6),
        ("usr_fox", "西安", "🏮", 34.2128, 108.9642, 3),
        ("usr_fox", "阿勒泰", "🌲", 48.5750, 87.4410, 1),
        ("usr_mochi", "北京", "🏛️", 39.9042, 116.4074, 5),
        ("usr_mochi", "京都", "⛩️", 35.0116, 135.7681, 3),
        ("usr_mochi", "西安", "🏮", 34.2128, 108.9642, 1),
        ("usr_azhe", "万宁", "🏄", 18.6221, 110.2035, 9),
        ("usr_azhe", "西安", "🏮", 34.2128, 108.9642, 2),
        ("usr_azhe", "厦门", "🌊", 24.4420, 118.1100, 3),
        ("usr_songguo", "成都", "🐼", 30.6586, 104.0648, 7),
        ("usr_songguo", "阿勒泰", "🌲", 48.5750, 87.4410, 2),
        ("usr_songguo", "西安", "🏮", 34.2128, 108.9642, 1),
        ("usr_juzi", "成都", "🐼", 30.6586, 104.0648, 10),
        ("usr_juzi", "重庆", "🌶️", 29.5630, 106.5516, 5),
        ("usr_juzi", "西安", "🏮", 34.2128, 108.9642, 2),
    ]
    for uid, city, emoji, lat, lng, cnt in extra_footprints:
        if db.get(User, uid):
            exists_fp = db.execute(
                select(Footprint).where(Footprint.user_id == uid, Footprint.city_name == city)
            ).scalar_one_or_none()
            if not exists_fp:
                db.add(Footprint(user_id=uid, city_name=city, emoji=emoji, lat=lat, lng=lng, visit_count=cnt))
    db.flush()

    if db.scalar(select(func.count(ChatRoom.id))) > 0:
        _seed_spatial_spots_and_posts(db)
        db.commit()
        return

    if not db.get(User, "usr_bear"):
        db.commit()
        return

    # 1. 多人旅行群聊：西安大唐不夜城周末搭子群
    grp_xian = ChatRoom(id="cht_grp_xian", room_type="GROUP", name="大唐不夜城周末夜逛小分队", owner_id="usr_bear")
    grp_dali = ChatRoom(id="cht_grp_dali", room_type="GROUP", name="大理洱海追风 4 人组", owner_id="usr_bear")
    dm_ali = ChatRoom(id="cht_dm_ali", room_type="DIRECT", name="长安阿梨", owner_id="usr_bear")
    dm_peach = ChatRoom(id="cht_dm_peach", room_type="DIRECT", name="桃子汽水", owner_id="usr_bear")
    dm_fox = ChatRoom(id="cht_dm_fox", room_type="DIRECT", name="阿宇", owner_id="usr_bear")
    db.add_all([grp_xian, grp_dali, dm_ali, dm_peach, dm_fox])
    db.flush()

    memberships = [
        ("cht_grp_xian", "usr_bear", "OWNER"),
        ("cht_grp_xian", "usr_ali", "MEMBER"),
        ("cht_grp_xian", "usr_peach", "MEMBER"),
        ("cht_grp_xian", "usr_azhe", "MEMBER"),
        ("cht_grp_dali", "usr_bear", "OWNER"),
        ("cht_grp_dali", "usr_peach", "MEMBER"),
        ("cht_grp_dali", "usr_fox", "MEMBER"),
        ("cht_grp_dali", "usr_mochi", "MEMBER"),
        ("cht_dm_ali", "usr_bear", "OWNER"),
        ("cht_dm_ali", "usr_ali", "MEMBER"),
        ("cht_dm_peach", "usr_bear", "OWNER"),
        ("cht_dm_peach", "usr_peach", "MEMBER"),
        ("cht_dm_fox", "usr_bear", "OWNER"),
        ("cht_dm_fox", "usr_fox", "MEMBER"),
    ]
    for rid, uid, role in memberships:
        if db.get(User, uid):
            db.add(ChatRoomMember(room_id=rid, user_id=uid, role=role))
    db.flush()

    db.add_all(
        [
            ChatMessage(room_id="cht_grp_xian", sender_id="usr_ali", content="今晚 7 点半盛唐密盒开演，大家先在大悦城天台拍大雁塔日落吧！"),
            ChatMessage(room_id="cht_grp_xian", sender_id="usr_peach", content="好耶！拍完我带大家去翠华路拐角吃现烤腊汁肉夹馍～"),
            ChatMessage(room_id="cht_grp_xian", sender_id="usr_azhe", content="我带了 35mm 定焦，曲江书城旁边那家隐世咖啡门口超好拍！"),
            ChatMessage(room_id="cht_grp_dali", sender_id="usr_fox", content="大理民宿的 2 晚房费我已经记进 AA 账本啦，大家可以随时看"),
            ChatMessage(room_id="cht_grp_dali", sender_id="usr_mochi", content="收到！明天下午 5 点 S 弯日落不见不散"),
            ChatMessage(room_id="cht_dm_ali", sender_id="usr_ali", content="嗨小熊！你到大唐不夜城附近直接找我，长安十二时辰里边的冰酪我请你吃"),
            ChatMessage(room_id="cht_dm_peach", sender_id="usr_peach", content="我刚把曲江几个宝藏小店标在首页地图上了，快点卡片看看！"),
            ChatMessage(room_id="cht_dm_fox", sender_id="usr_fox", content="周末去西安的高铁票买好了吗？要不要建个行程房一起排"),
        ]
    )
    db.flush()
    _seed_spatial_spots_and_posts(db)
    db.commit()


def _seed_spatial_spots_and_posts(db: Session) -> None:
    """灌入覆盖全国 5 城、22 个地点桶、36 篇真实多帖的丰富验证数据集（幂等）"""
    if db.scalar(select(func.count(Spot.id))) > 0:
        return
    if not db.get(User, "usr_bear"):
        return

    # 22 个真实地点桶：西安大唐不夜城密集街区(10个，含近距离防重叠验证) + 西安钟楼片区(3个) + 成都(3个) + 大理(2个) + 厦门(2个) + 万宁(2个)
    spot_specs = [
        # --- 西安 · 大唐不夜城 / 曲江密集步行圈（10 个近距打卡点，完美验证屏幕防重叠 + 放大展开微圆点 + 同地多帖） ---
        ("spt_xa_datang", "西安", "大唐不夜城", "大唐不夜城 · 盛唐密盒主街", "盛唐密盒主街", "必逛街区", "慈恩东路步行街中段", 34.2122, 108.9642, 0xFFFFECEA, 0xFFE04843, "spot_datang"),
        ("spt_xa_dayanta", "西安", "大唐不夜城", "大雁塔北广场 · 音乐喷泉", "大雁塔北广场", "景点打卡", "慈恩路与雁塔北路交汇", 34.2224, 108.9642, 0xFFFFF6E6, 0xFFD9821E, "spot_dayanta"),
        ("spt_xa_changan12", "西安", "大唐不夜城", "长安十二时辰主题街区", "长安十二时辰", "必逛街区", "曼蒂广场东侧主题街区", 34.2156, 108.9698, 0xFFF2EEFF, 0xFF6B5CE7, "spot_changan12"),
        ("spt_xa_coffee", "西安", "大唐不夜城", "曲江书城旁 · 隐世庭院咖啡", "曲江隐世咖啡", "宝藏小店", "芙蓉南路曲江书城西巷", 34.2082, 108.9696, 0xFFE6F8F1, 0xFF1A966E, "spot_coffee"),
        ("spt_xa_furong", "西安", "大唐不夜城", "大唐芙蓉园 · 紫云楼湖畔", "紫云楼夜景", "拍照机位", "芙蓉西路御苑门内湖东", 34.2128, 108.9762, 0xFFE8F4FF, 0xFF2878DA, "spot_furong"),
        ("spt_xa_rooftop", "西安", "大唐不夜城", "大悦城 4F 天台 · 悟空机位", "大悦城天台", "拍照机位", "慈恩西路西安大悦城4楼", 34.2176, 108.9588, 0xFFFEEEF5, 0xFFD64584, "spot_rooftop"),
        ("spt_xa_roujiamo", "西安", "大唐不夜城", "翠华路小巷 · 老米家肉夹馍", "翠华路肉夹馍", "美食小巷", "翠华南路老街转角食铺", 34.2116, 108.9574, 0xFFFFF1E4, 0xFFD66522, "spot_roujiamo"),
        # 紧邻主街的 3 个高密度小店（默认 zoom=14.5 会自动降级为彩色微圆点，双指放大至 zoom=16 自动弹出完整卡片！）
        ("spt_xa_budaoweng", "西安", "大唐不夜城", "开元广场 · 不倒翁小姐姐机位", "不倒翁广场", "拍照机位", "大唐不夜城南口开元广场", 34.2096, 108.9643, 0xFFFEEEF5, 0xFFD64584, "spot_datang"),
        ("spt_xa_chahuanong", "西安", "大唐不夜城", "茶话弄 · 慈恩镇桂花引", "茶话弄慈恩店", "宝藏小店", "大雁塔南广场东侧街角", 34.2141, 108.9653, 0xFFE6F8F1, 0xFF1A966E, "spot_coffee"),
        ("spt_xa_museum", "西安", "大唐不夜城", "陕西历史博物馆 · 珍宝馆", "陕历博打卡", "景点打卡", "小寨东路91号", 34.2242, 108.9554, 0xFFFFF6E6, 0xFFD9821E, "spot_dayanta"),

        # --- 西安 · 钟楼回民街片区（验证同城双商圈聚合） ---
        ("spt_xa_bell", "西安", "钟楼回民街", "开元商城 5F · 钟楼夜景露台", "钟楼露台机位", "拍照机位", "东大街开元商城五楼观景台", 34.2594, 108.9478, 0xFFE8F4FF, 0xFF2878DA, "spot_datang"),
        ("spt_xa_sajinqiao", "西安", "钟楼回民街", "洒金桥早市 · 甑糕与胡辣汤", "洒金桥碳水街", "美食小巷", "莲湖区洒金桥北段", 34.2682, 108.9385, 0xFFFFF1E4, 0xFFD66522, "spot_roujiamo"),
        ("spt_xa_citywall", "西安", "钟楼回民街", "永宁门城墙 · 落日环城骑行", "永宁门城墙", "必逛街区", "南门永宁门登城口", 34.2512, 108.9470, 0xFFFFECEA, 0xFFE04843, "spot_dayanta"),

        # --- 成都 · 玉林太古里片区 ---
        ("spt_cd_yulin", "成都", "玉林太古里", "玉林西路 · 独立插画与精酿巷", "玉林西路小店", "宝藏小店", "武侯区玉林西路", 30.6312, 104.0588, 0xFFE6F8F1, 0xFF1A966E, "cover_chengdu"),
        ("spt_cd_panda", "成都", "熊猫基地", "大熊猫基地 6 号别墅看花花", "熊猫基地花花", "景点打卡", "成华区熊猫大道", 30.7330, 104.1450, 0xFFFFF6E6, 0xFFD9821E, "cover_chengdu"),
        ("spt_cd_jianshe", "成都", "玉林太古里", "建设路小吃街 · 烤苕皮与冰粉", "建设路夜市", "美食小巷", "成华区建设巷", 30.6742, 104.1021, 0xFFFFF1E4, 0xFFD66522, "cover_chengdu"),

        # --- 大理 · 洱海西岸 ---
        ("spt_dl_sbay", "大理", "洱海西岸", "磻溪村 S 弯 · 薄荷绿单车追日落", "洱海 S 弯骑行", "拍照机位", "洱海西岸生态廊道", 25.7640, 100.1725, 0xFFE8F4FF, 0xFF2878DA, "cover_dali"),
        ("spt_dl_xizhou", "大理", "洱海西岸", "喜洲古镇 · 麦田咖啡与破酥粑粑", "喜洲麦田咖啡", "宝藏小店", "喜洲镇四方街麦田边", 25.8535, 100.1301, 0xFFFFF6E6, 0xFFD9821E, "cover_dali"),

        # --- 厦门 · 沙坡尾环岛路 ---
        ("spt_xm_shapowei", "厦门", "沙坡尾环岛路", "沙坡尾艺术西区 · 避风坞咖啡", "沙坡尾避风坞", "必逛街区", "思明区大学路沙坡尾", 24.4388, 118.0865, 0xFFFFECEA, 0xFFE04843, "cover_xiamen"),
        ("spt_xm_huangcuo", "厦门", "沙坡尾环岛路", "黄厝沙滩 · 孤独的树橘子海", "黄厝橘子海", "拍照机位", "环岛南路黄厝海滩", 24.4420, 118.1592, 0xFFFFF1E4, 0xFFD66522, "cover_xiamen"),

        # --- 万宁 · 日月湾冲浪 ---
        ("spt_wn_riyue", "万宁", "日月湾海岸", "日月湾 · 椰林公路与新手冲浪课", "日月湾冲浪", "景点打卡", "万宁日月湾海滨公路", 18.6221, 110.2035, 0xFFE6F8F1, 0xFF1A966E, "cover_wanning"),
        ("spt_wn_shimei", "万宁", "日月湾海岸", "石梅湾 · 凤凰九里海边书屋", "石梅湾海边书屋", "宝藏小店", "石梅湾旅游度假区", 18.6690, 110.2790, 0xFFE8F4FF, 0xFF2878DA, "cover_wanning"),
    ]

    for sid, city, dist, name, short_n, cat, addr, lat, lng, bg, accent, cov in spot_specs:
        db.add(
            Spot(
                id=sid,
                city_name=city,
                district_name=dist,
                name=name,
                short_name=short_n,
                category=cat,
                address_hint=addr,
                lat=lat,
                lng=lng,
                geohash=encode_geohash(lat, lng),
                card_bg_hex=bg,
                card_accent_hex=accent,
                cover_key=cov,
            )
        )
    db.flush()

    # 36 篇真实多帖（同一个地点下有多位不同用户发布的多篇帖子，用来彻底验证「同地多帖层叠卡片 + 抽屉翻看多帖」！）
    post_specs = [
        # 大唐不夜城主街：4 篇不同用户的帖子！
        ("pst_dt_1", "spt_xa_datang", "usr_ali", "大唐不夜城 19:30 亮灯瞬间太震撼！", "整条诗词灯廊亮灯那一刻真的像梦回大唐！沿着大唐不夜城步行街往南走，20:30 蹲一场盛唐密盒互动，两位老师接梗笑死人。", ["res:spot_datang", "res:spot_changan12", "res:spot_furong"], "必逛街区", "AI 已从正文中识别出 2 处具体打卡点", [{"day_index": 1, "title": "大唐不夜城诗词灯廊", "event_type": "WALKING", "lat": 34.2122, "lng": 108.9642, "start_time": "19:30", "note": "唐风灯笼街夜景"}, {"day_index": 1, "title": "盛唐密盒演出舞台", "event_type": "PLAY", "lat": 34.2108, "lng": 108.9644, "start_time": "20:30", "note": "现场互动演艺"}], 1280, 496),
        ("pst_dt_2", "spt_xa_datang", "usr_azhe", "夜拍攻略：手机拍不夜城不糊的 3 个机位", "带了 35mm 定焦来扫街！人多的时候把机位抬高拍诗词吊灯，曝光往下拉 0.7 档，红金氛围感直接拉满。", ["res:spot_datang", "res:spot_dayanta"], "拍照机位", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "大唐不夜城诗词吊灯中轴线", "event_type": "PLAY", "lat": 34.2122, "lng": 108.9642, "start_time": "20:00", "note": "仰拍避开人群"}], 865, 340),
        ("pst_dt_3", "spt_xa_datang", "usr_peach", "穿唐制汉服逛不夜城，被问爆的路线", "从大雁塔南广场一路慢走到开元广场，沿街好多唐风文创雪糕和桂花酥，边吃边拍完全不累！", ["res:spot_changan12", "res:spot_datang"], "必逛街区", None, [], 642, 215),
        ("pst_dt_4", "spt_xa_datang", "usr_bear", "和朋友夜逛长安的松弛感", "晚风吹过鼓乐声响起的时候，忽然觉得和好朋友一起出来走走真是太棒的事。", ["res:spot_datang"], "随手拍", None, [], 318, 92),

        # 大雁塔北广场：3 篇帖子！
        ("pst_dyt_1", "spt_xa_dayanta", "usr_ali", "大雁塔北广场蓝调时刻音乐喷泉", "傍晚 19:00 蓝调时刻来大雁塔北广场看音乐喷泉真的太绝了！站在广场东侧阶梯上，古塔剪影配金色水幕完全没有遮挡。", ["res:spot_dayanta", "res:spot_datang", "res:spot_rooftop"], "景点打卡", "AI 已从正文中识别出 2 处具体打卡点", [{"day_index": 1, "title": "大雁塔北广场音乐喷泉", "event_type": "PLAY", "lat": 34.2224, "lng": 108.9642, "start_time": "19:00", "note": "广场东侧阶梯最佳视角"}, {"day_index": 1, "title": "慈恩镇长安茶馆", "event_type": "RESTAURANT", "lat": 34.2202, "lng": 108.9658, "start_time": "20:00", "note": "歇脚喝桂花乌龙"}], 924, 312),
        ("pst_dyt_2", "spt_xa_dayanta", "usr_mochi", "喷泉避坑时间表！亲测 21:00 场人最少", "19:00 场挤得水泄不通，其实 21:00 最后一场视野开阔很多，还能拍到大雁塔全亮灯的倒影。", ["res:spot_dayanta"], "景点打卡", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "大雁塔北广场 21:00 喷泉场", "event_type": "PLAY", "lat": 34.2224, "lng": 108.9642, "start_time": "20:45", "note": "提前15分钟占前排"}], 512, 289),
        ("pst_dyt_3", "spt_xa_dayanta", "usr_fox", "站在大雁塔脚下吹晚风", "带爸妈和朋友一起来转了一圈，灯光打在千年砖塔上很有历史厚重感。", ["res:spot_dayanta", "res:spot_furong"], "随手拍", None, [], 280, 64),

        # 长安十二时辰：3 篇帖子！
        ("pst_ca_1", "spt_xa_changan12", "usr_peach", "长安十二时辰沉浸式逛吃半日", "室内恒温还原唐风市集，负一楼霓裳羽衣舞和二楼回廊俯拍上元灯楼都超级出片，逛累了吃许鹤子胡饼配桂花冰酪。", ["res:spot_changan12", "res:spot_datang", "res:spot_roujiamo"], "必逛街区", "AI 已从正文中识别出 2 处具体打卡点", [{"day_index": 1, "title": "长安十二时辰主题街区", "event_type": "PLAY", "lat": 34.2156, "lng": 108.9698, "start_time": "14:30", "note": "沉浸式唐风演出与任务"}, {"day_index": 1, "title": "许鹤子胡饼与冰酪摊", "event_type": "RESTAURANT", "lat": 34.2152, "lng": 108.9695, "start_time": "16:30", "note": "现烤胡饼配桂花冰酪"}], 786, 264),
        ("pst_ca_2", "spt_xa_changan12", "usr_mochi", "二楼花灯回廊机位太像电影画面了", "买完票直奔二楼东侧廊桥俯拍大厅霓裳舞，下午三点半那场演出灯光最绝！", ["res:spot_changan12"], "拍照机位", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "长安十二时辰二楼廊桥", "event_type": "PLAY", "lat": 34.2156, "lng": 108.9698, "start_time": "15:30", "note": "俯拍大厅花灯与演出"}], 490, 178),
        ("pst_ca_3", "spt_xa_changan12", "usr_juzi", "里面的唐风小吃居然不踩雷！", "火晶柿子和水晶柿子饼一口爆汁，逛两小时刚好躲开下午太阳。", ["res:spot_changan12", "res:spot_roujiamo"], "美食小巷", None, [], 356, 121),

        # 曲江隐世咖啡：2 篇帖子（首篇纯心情无推荐框，第二篇带具体咖啡店！）
        ("pst_cf_1", "spt_xa_coffee", "usr_songguo", "在曲江拐角晒了一下午太阳", "不想去人挤人的地方，下午窝在落地窗边听黑胶写手账，微风吹过院子里的银杏叶，整个人都被治愈到了。", ["res:spot_coffee", "res:spot_rooftop"], "宝藏小店", None, [], 542, 148),
        ("pst_cf_2", "spt_xa_coffee", "usr_bear", "曲江书城西巷的桂花 Dirty 太绝了", "书城西侧拐角原木小院里的咖啡馆，点一杯长安桂花 Dirty 还能免费盖西安限定纪念章。", ["res:spot_coffee"], "宝藏小店", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "曲江书城西巷庭院咖啡", "event_type": "RESTAURANT", "lat": 34.2082, "lng": 108.9696, "start_time": "15:00", "note": "桂花Dirty+免费集章"}], 410, 132),

        # 大唐芙蓉园紫云楼：2 篇帖子
        ("pst_fr_1", "spt_xa_furong", "usr_azhe", "大唐芙蓉园 · 紫云楼湖畔镜面倒影", "从御苑门进大唐芙蓉园，20:00 走到紫云楼对面湖畔栈桥，平静湖面把金色楼阁完整倒映出来，手机 3 倍长焦直接封神。", ["res:spot_furong", "res:spot_datang"], "拍照机位", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "大唐芙蓉园紫云楼湖畔栈桥", "event_type": "PLAY", "lat": 34.2128, "lng": 108.9762, "start_time": "20:00", "note": "拍金色宫殿水面倒影"}], 673, 219),
        ("pst_fr_2", "spt_xa_furong", "usr_ali", "御苑门顺时针环湖不走回头路", "建议晚上 7 点入园，先看陆羽茶社夜景再去紫云楼看灯光秀，湖风吹着超惬意。", ["res:spot_furong"], "景点打卡", None, [], 388, 105),

        # 大悦城天台：2 篇帖子
        ("pst_jc_1", "spt_xa_rooftop", "usr_mochi", "大悦城 4F 天台免费拍悟空与大雁塔", "从 3 号门直梯上 4 楼观景台，17:45 黄金日落时分能和悟空雕塑、大雁塔完美同框，楼下顺手买杯茶话弄。", ["res:spot_rooftop", "res:spot_dayanta"], "拍照机位", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "西安大悦城 4F 悟空观景台", "event_type": "PLAY", "lat": 34.2176, "lng": 108.9588, "start_time": "17:45", "note": "免费拍大雁塔日落同框"}], 1045, 408),
        ("pst_jc_2", "spt_xa_rooftop", "usr_juzi", "3 楼查特花园人更少！同样能拍到大雁塔", "4 楼排队拍悟空的话可以先去 3 楼露台花园拍全身照，背景一样有大雁塔！", ["res:spot_rooftop"], "拍照机位", None, [], 476, 165),

        # 翠华路肉夹馍：2 篇帖子
        ("pst_rjm_1", "spt_xa_roujiamo", "usr_juzi", "翠华路小巷 20 年现烤酥皮肉夹馍", "避开景区网红排队店！往西多走 5 分钟到翠华路老街转角，白吉馍外酥里嫩配一瓶冰峰和热丸子汤幸福感爆棚！", ["res:spot_roujiamo", "res:spot_coffee"], "美食小巷", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "翠华路老米家腊汁肉夹馍", "event_type": "RESTAURANT", "lat": 34.2116, "lng": 108.9574, "start_time": "12:15", "note": "优质肉夹馍+冰峰+丸子汤"}], 815, 342),
        ("pst_rjm_2", "spt_xa_roujiamo", "usr_fox", "本地 taxi 师傅强烈安利的碳水小馆", "肥瘦相间的腊汁肉剁得超香，一定要趁刚出炉还烫手的时候咬第一口！", ["res:spot_roujiamo"], "美食小巷", None, [], 392, 114),

        # 3 个大唐不夜城高密度微圆点小店（放大至 zoom=16 自动弹出完整卡片！）
        ("pst_bdw_1", "spt_xa_budaoweng", "usr_peach", "开元广场不倒翁小姐姐牵手攻略", "每晚 19:30 第一场开演前 20 分钟去西侧栏杆第一排，眼神互动超温柔～", ["res:spot_datang"], "拍照机位", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "开元广场不倒翁演出点", "event_type": "PLAY", "lat": 34.2096, "lng": 108.9643, "start_time": "19:30", "note": "提前20分钟占栏杆位"}], 420, 130),
        ("pst_chn_1", "spt_xa_chahuanong", "usr_songguo", "茶话弄慈恩镇店 · 桂花引配夜景绝了", "来西安必喝的第一杯奶茶！点微糖去冰桂花引，奶香和乌龙茶底很清爽。", ["res:spot_coffee"], "宝藏小店", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "茶话弄慈恩镇店", "event_type": "RESTAURANT", "lat": 34.2141, "lng": 108.9653, "start_time": "18:00", "note": "招牌桂花引微糖去冰"}], 365, 112),
        ("pst_mus_1", "spt_xa_museum", "usr_ali", "陕历博抢票与 2 小时精华路线", "提前 3 天蹲点放票！进门先看何家村窖藏珍宝馆的镶金兽首玛瑙杯，太震撼了。", ["res:spot_dayanta", "res:spot_changan12"], "景点打卡", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "陕西历史博物馆珍宝馆", "event_type": "PLAY", "lat": 34.2242, "lng": 108.9554, "start_time": "09:30", "note": "必看镶金兽首玛瑙杯"}], 618, 240),

        # 西安 · 钟楼回民街片区（3 处）
        ("pst_bell_1", "spt_xa_bell", "usr_azhe", "开元商城 5 楼露台拍钟楼蓝调全景", "免费机位！19:15 钟楼亮灯瞬间配晚霞，手机广角和长焦都能出大片。", ["res:spot_datang", "res:spot_dayanta"], "拍照机位", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "开元商城5F观景露台", "event_type": "PLAY", "lat": 34.2594, "lng": 108.9478, "start_time": "19:15", "note": "免费拍钟楼全景机位"}], 790, 310),
        ("pst_sjq_1", "spt_xa_sajinqiao", "usr_juzi", "早起冲洒金桥碳水早市！", "胖子甑糕、马二酸汤水饺、肉丸胡辣汤一条街全搞定，本地烟火气拉满！", ["res:spot_roujiamo"], "美食小巷", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "洒金桥早市美食街", "event_type": "RESTAURANT", "lat": 34.2682, "lng": 108.9385, "start_time": "08:30", "note": "甑糕+胡辣汤+酸汤水饺"}], 685, 295),
        ("pst_cw_1", "spt_xa_citywall", "usr_fox", "永宁门登城墙骑行追一场古城落日", "17:00 从永宁门上城墙租双人单车往西骑，夕阳洒在灰砖垛口上超级浪漫。", ["res:spot_dayanta"], "必逛街区", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "西安城墙永宁门段骑行", "event_type": "BICYCLE", "lat": 34.2512, "lng": 108.9470, "start_time": "17:00", "note": "落日城墙骑行"}], 540, 180),

        # 成都（4 篇）
        ("pst_cd_1", "spt_cd_yulin", "usr_songguo", "玉林西路好逛到停不下来的独立小店", "一下午连逛了三家复古插画书店和黑胶咖啡馆，晚上顺路在街边喝杯精酿太松弛了。", ["res:cover_chengdu", "res:spot_coffee"], "宝藏小店", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "玉林西路独立小店街", "event_type": "WALKING", "lat": 30.6312, "lng": 104.0588, "start_time": "14:30", "note": "复古插画店+社区咖啡"}], 720, 260),
        ("pst_cd_2", "spt_cd_yulin", "usr_juzi", "玉林路巷子里的冷锅串串绝绝子", "逛完小店直接拐进玉林东路吃冷锅串串，红油香而不燥，配冰粉超解辣！", ["res:cover_chengdu"], "美食小巷", None, [], 430, 140),
        ("pst_cd_3", "spt_cd_panda", "usr_peach", "早上 7:45 冲大熊猫基地南门看花花！", "南门进坐观光车直奔 6 号别墅，花花啃笋的样子萌化了！", ["res:cover_chengdu"], "景点打卡", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "大熊猫基地 6 号别墅", "event_type": "PLAY", "lat": 30.7330, "lng": 104.1450, "start_time": "07:45", "note": "早起看顶流花花"}], 890, 320),
        ("pst_cd_4", "spt_cd_jianshe", "usr_juzi", "建设路夜市 50 块吃到扶墙出", "烤苕皮加酸萝卜、奶油蛋烘糕、狼牙土豆，每样都闭眼冲！", ["res:cover_chengdu"], "美食小巷", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "建设路小吃街", "event_type": "RESTAURANT", "lat": 30.6742, "lng": 104.1021, "start_time": "18:00", "note": "烤苕皮+蛋烘糕+冰粉"}], 610, 230),

        # 大理（3 篇）
        ("pst_dl_1", "spt_dl_sbay", "usr_peach", "磻溪村 S 弯租辆薄荷绿单车追日落", "下午 5 点洱海西岸光线最温柔，海鸥就在头顶飞，随手一拍都是日系电影感！", ["res:cover_dali"], "拍照机位", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "磻溪村 S 弯生态廊道", "event_type": "BICYCLE", "lat": 25.7640, "lng": 100.1725, "start_time": "16:30", "note": "骑行吹洱海晚风"}], 950, 410),
        ("pst_dl_2", "spt_dl_sbay", "usr_fox", "避开 S 弯人潮的小众木栈道", "顺着生态廊道往北多骑 800 米，基本没人，苍山倒影看得更清！", ["res:cover_dali"], "拍照机位", None, [], 480, 195),
        ("pst_dl_3", "spt_dl_xizhou", "usr_bear", "喜洲麦田咖啡配现烤玫瑰破酥粑粑", "坐在稻田边发呆看云卷云舒，大理真的让人不想回家。", ["res:cover_dali", "res:spot_coffee"], "宝藏小店", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "喜洲古镇麦田咖啡", "event_type": "RESTAURANT", "lat": 25.8535, "lng": 100.1301, "start_time": "10:00", "note": "麦浪背景+现烤粑粑"}], 710, 280),

        # 厦门（2 篇）
        ("pst_xm_1", "spt_xm_shapowei", "usr_peach", "沙坡尾避风坞拍双子塔彩色小楼", "老渔港改造的文艺街区，边喝冰美式边看彩色骑楼和双子塔同框，超好逛！", ["res:cover_xiamen"], "必逛街区", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "沙坡尾艺术西区", "event_type": "WALKING", "lat": 24.4388, "lng": 118.0865, "start_time": "11:00", "note": "避风坞与独立小店"}], 680, 240),
        ("pst_xm_2", "spt_xm_huangcuo", "usr_azhe", "黄厝海滩 17:15 等一场橘子海日落", "沿着环岛路骑车到孤独的树，海面被晚霞染成橘金色太浪漫了。", ["res:cover_xiamen"], "拍照机位", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "黄厝海滩孤独的树", "event_type": "PLAY", "lat": 24.4420, "lng": 118.1592, "start_time": "17:15", "note": "橘子海日落绝佳机位"}], 740, 290),

        # 万宁（2 篇）
        ("pst_wn_1", "spt_wn_riyue", "usr_azhe", "日月湾新手 2 小时成功站板冲浪！", "上午学冲浪，下午开敞篷车逛椰林海滨公路，晚上吃一锅酸辣开胃的糟粕醋！", ["res:cover_wanning"], "景点打卡", "AI 已从正文中识别出 1 处具体打卡点", [{"day_index": 1, "title": "日月湾新手冲浪体验", "event_type": "PLAY", "lat": 18.6221, "lng": 110.2035, "start_time": "09:30", "note": "教练一对一2小时站板"}], 590, 215),
        ("pst_wn_2", "spt_wn_shimei", "usr_songguo", "石梅湾海边书屋听海浪发呆", "推开书屋后门就是白沙滩和清澈果冻海，太适合放空一下午。", ["res:cover_wanning", "res:spot_coffee"], "宝藏小店", None, [], 435, 160),
    ]

    for pid, sid, uid, title, body, imgs, tag, ai_sum, ai_stops, likes, bms in post_specs:
        db.add(
            Post(
                id=pid,
                spot_id=sid,
                author_id=uid,
                title=title,
                body_text=body,
                images_json=json.dumps(imgs, ensure_ascii=False),
                style_tag=tag,
                ai_scan_summary=ai_sum,
                ai_stops_json=json.dumps(ai_stops, ensure_ascii=False),
                like_count=likes,
                bookmark_count=bms,
            )
        )
    db.flush()

    db.add_all(
        [
            PostComment(post_id="pst_dt_1", author_id="usr_azhe", content="20:30 那场密盒包袱最密，手机拍夜景记得拉低曝光！"),
            PostComment(post_id="pst_dt_1", author_id="usr_peach", content="已加入我和朋友周末的行程房啦～"),
            PostComment(post_id="pst_dyt_1", author_id="usr_peach", content="喷泉 19:00 和 21:00 各有一场，提前 15 分钟占位最稳"),
            PostComment(post_id="pst_jc_1", author_id="usr_juzi", content="3 号门直梯上 4 楼最快，日落前 20 分钟光线最柔！"),
            PostComment(post_id="pst_rjm_1", author_id="usr_fox", content="一定要点肥瘦相间的优质馍配一碗热丸子汤！"),
        ]
    )
    db.flush()


def seed_demo_data(db: Session) -> None:
    if db.scalar(select(func.count(User.id))) > 0:
        _seed_extra_users_and_chats(db)
        return

    pwd = hash_password("password123")
    u_bear = User(
        id="usr_bear",
        username="bear",
        password_hash=pwd,
        nickname="小熊漫游家",
        avatar_emoji="🐻",
        bio="喜欢慢节奏海岛与手账记录",
        home_city="上海",
        home_lat=31.2304,
        home_lng=121.4737,
        travel_taste_json=json.dumps(["躺平治愈", "美食寻味", "胶片手账"], ensure_ascii=False),
    )
    u_peach = User(
        id="usr_peach",
        username="peach",
        password_hash=pwd,
        nickname="桃子汽水",
        avatar_emoji="🍑",
        bio="周末特种兵 & 咖啡地图收藏者",
        home_city="杭州",
        home_lat=30.2741,
        home_lng=120.1551,
        travel_taste_json=json.dumps(["咖啡探店", "海岛放空"], ensure_ascii=False),
    )
    u_fox = User(
        id="usr_fox",
        username="fox",
        password_hash=pwd,
        nickname="阿宇",
        avatar_emoji="🦊",
        bio="自驾规划狂魔 & AA 记账担当",
        home_city="上海",
        travel_taste_json=json.dumps(["自驾公路", "搭子热议"], ensure_ascii=False),
    )
    u_mochi = User(
        id="usr_mochi",
        username="mochi",
        password_hash=pwd,
        nickname="糯米团子",
        avatar_emoji="🍡",
        bio="京都抹茶与铁道旅行爱好者",
        home_city="北京",
        travel_taste_json=json.dumps(["美食寻味", "搭子热议"], ensure_ascii=False),
    )
    db.add_all([u_bear, u_peach, u_fox, u_mochi])
    db.flush()

    db.add_all(
        [
            UserFollow(follower_id=u_bear.id, followee_id=u_peach.id),
            UserFollow(follower_id=u_bear.id, followee_id=u_fox.id),
            UserFollow(follower_id=u_bear.id, followee_id=u_mochi.id),
        ]
    )

    # 1. 多人协同示范行程房（大理）
    t_dali = Trip(
        id="trp_dali_demo",
        owner_id=u_bear.id,
        title="云南大理·躺平看云 3 日游",
        city_name="大理",
        cover_emoji="⛵",
        center_lat=25.7145,
        center_lng=100.1932,
        start_date="2026-05-01",
        days_count=3,
        style_tags_json=json.dumps(["躺平治愈", "搭子热议"], ensure_ascii=False),
        highlight_note="S 弯骑薄荷绿小电驴、喜洲麦田咖啡、苍山脚下发呆",
        visibility="PUBLIC",
        invite_code="DALI88",
        like_count=920,
        bookmark_count=340,
        fork_count=412,
    )
    t_xiamen = Trip(
        id="trp_xiamen_pub",
        owner_id=u_peach.id,
        title="厦门·橘子海与鼓浪屿 3 日",
        city_name="厦门",
        cover_emoji="🌊",
        center_lat=24.4420,
        center_lng=118.1100,
        start_date="2026-06-12",
        days_count=3,
        style_tags_json=json.dumps(["海岛放空", "美食寻味"], ensure_ascii=False),
        highlight_note="沙坡尾拍彩色小楼、环岛路骑双人车、黄厝等橘子海日落",
        visibility="PUBLIC",
        invite_code="XIAM99",
        like_count=518,
        bookmark_count=210,
        fork_count=195,
    )
    t_kyoto = Trip(
        id="trp_kyoto_pub",
        owner_id=u_mochi.id,
        title="京都·抹茶与鸭川慢骑 4 日",
        city_name="京都",
        cover_emoji="⛩️",
        center_lat=35.0050,
        center_lng=135.7680,
        start_date="2026-11-10",
        days_count=4,
        style_tags_json=json.dumps(["搭子热议", "美食寻味"], ensure_ascii=False),
        highlight_note="鸭川跳乌龟、岚山小火车、三年坂清晨散步",
        visibility="PUBLIC",
        invite_code="KYOT66",
        like_count=1140,
        bookmark_count=620,
        fork_count=528,
    )
    db.add_all([t_dali, t_xiamen, t_kyoto])
    db.flush()

    db.add_all(
        [
            TripMember(trip_id=t_dali.id, user_id=u_bear.id, role="OWNER"),
            TripMember(trip_id=t_dali.id, user_id=u_peach.id, role="EDITOR"),
            TripMember(trip_id=t_dali.id, user_id=u_fox.id, role="EDITOR"),
            TripMember(trip_id=t_xiamen.id, user_id=u_peach.id, role="OWNER"),
            TripMember(trip_id=t_kyoto.id, user_id=u_mochi.id, role="OWNER"),
        ]
    )

    db.add_all(
        [
            TripEvent(id="evt_dl_1", trip_id=t_dali.id, day_index=1, order_index=0, event_type="TRAIN", poi_id="poi_dali_station", title="大理站抵达", address="大理市巍山路", lat=25.5892, lng=100.2498, start_time="10:30", duration_min=30, note="出站打车去才村民宿", created_by=u_bear.id),
            TripEvent(id="evt_dl_2", trip_id=t_dali.id, day_index=1, order_index=1, event_type="CUSTOM_HOTEL", poi_id="poi_dali_inn", title="洱海海景民宿", address="才村码头", lat=25.7145, lng=100.1932, start_time="11:30", duration_min=60, note="阳台直接看苍山洱海", created_by=u_peach.id),
            TripEvent(id="evt_dl_3", trip_id=t_dali.id, day_index=1, order_index=2, event_type="BICYCLE", poi_id="poi_dali_sbay", title="磻溪村 S 弯骑行追日落", address="洱海西岸生态廊道", lat=25.7640, lng=100.1725, start_time="16:00", duration_min=120, note="租薄荷绿小电驴", created_by=u_peach.id),
            TripEvent(id="evt_dl_4", trip_id=t_dali.id, day_index=2, order_index=0, event_type="PLAY", poi_id="poi_dali_xizhou", title="喜洲古镇稻田咖啡", address="喜洲镇四方街", lat=25.8535, lng=100.1301, start_time="09:30", duration_min=150, note="必吃破酥粑粑", created_by=u_bear.id),
            TripEvent(id="evt_xm_1", trip_id=t_xiamen.id, day_index=1, order_index=0, event_type="WALKING", poi_id="poi_xm_shapowei", title="沙坡尾艺术西区", address="思明区沙坡尾", lat=24.4388, lng=118.0865, start_time="10:30", duration_min=120, note="拍双子塔同框", created_by=u_peach.id),
            TripEvent(id="evt_xm_2", trip_id=t_xiamen.id, day_index=1, order_index=1, event_type="PLAY", poi_id="poi_xm_huangcuo", title="黄厝沙滩看日落", address="环岛南路", lat=24.4420, lng=118.1592, start_time="17:15", duration_min=90, note="橘子海绝美机位", created_by=u_peach.id),
            TripEvent(id="evt_ky_1", trip_id=t_kyoto.id, day_index=1, order_index=0, event_type="PLAY", poi_id="poi_kyoto_kiyomizu", title="清水寺 & 二三年坂", address="京都市东山区", lat=34.9949, lng=135.7850, start_time="08:00", duration_min=120, note="早起避开人潮", created_by=u_mochi.id),
        ]
    )

    c1 = CandidatePoi(id="cnd_shaxi", trip_id=t_dali.id, proposed_by=u_peach.id, poi_id="poi_dali_shaxi", name="沙溪古镇先锋书局", event_type="PLAY", lat=26.3182, lng=99.8490, reason="茶马古道古戏台像宫崎骏动画！")
    c2 = CandidatePoi(id="cnd_coffee", trip_id=t_dali.id, proposed_by=u_fox.id, poi_id="poi_dali_coffee", name="心邸咖啡日出窗", event_type="RESTAURANT", lat=25.7192, lng=100.1910, reason="早上 7 点丁达尔光线无敌")
    db.add_all([c1, c2])
    db.flush()

    db.add_all(
        [
            PoiVote(candidate_id=c1.id, user_id=u_peach.id, vote_type="UP"),
            PoiVote(candidate_id=c1.id, user_id=u_bear.id, vote_type="UP"),
            PoiVote(candidate_id=c2.id, user_id=u_fox.id, vote_type="UP"),
        ]
    )

    db.add(Comment(trip_id=t_dali.id, target_type="EVENT", target_id="evt_dl_3", user_id=u_peach.id, content="我带了拍立得相纸，S 弯下午 5 点光线最好！"))

    db.add_all(
        [
            ChecklistItem(trip_id=t_dali.id, category="证件交通", title="身份证 & 驾驶证", assignee_user_id=u_bear.id, is_checked=True),
            ChecklistItem(trip_id=t_dali.id, category="电子装备", title="拍立得 + 3盒相纸", assignee_user_id=u_peach.id, is_checked=True),
            ChecklistItem(trip_id=t_dali.id, category="电子装备", title="20000mAh 充电宝 + 排插", assignee_user_id=u_fox.id, is_checked=False),
        ]
    )

    db.add(
        LedgerExpense(
            trip_id=t_dali.id,
            payer_user_id=u_fox.id,
            title="洱海海景民宿 2 晚房费",
            category="住宿",
            amount=1200.0,
            currency="CNY",
            amount_cny=1200.0,
            exchange_rate=1.0,
            split_mode="EQUAL",
            splits_json=json.dumps({u_bear.id: 400.0, u_peach.id: 400.0, u_fox.id: 400.0}),
        )
    )

    col = PlaceCollection(owner_id=u_bear.id, title="大理必喝咖啡清单", description="洱海沿线高颜值咖啡馆合集", city_name="大理", is_public=True)
    db.add(col)
    db.flush()
    db.add(PlaceCollectionItem(collection_id=col.id, poi_id="poi_dali_xizhou", name="喜洲稻田咖啡", category="RESTAURANT", lat=25.8535, lng=100.1301, remark="视野开阔", added_by=u_bear.id))

    db.add_all(
        [
            Footprint(user_id=u_bear.id, city_name="大理", emoji="⛵", lat=25.71, lng=100.19, visit_count=2),
            Footprint(user_id=u_bear.id, city_name="厦门", emoji="🌊", lat=24.44, lng=118.11, visit_count=1),
            Footprint(user_id=u_peach.id, city_name="大理", emoji="⛵", lat=25.71, lng=100.19, visit_count=1),
            Footprint(user_id=u_peach.id, city_name="厦门", emoji="🌊", lat=24.44, lng=118.11, visit_count=3),
            Footprint(user_id=u_fox.id, city_name="大理", emoji="⛵", lat=25.71, lng=100.19, visit_count=1),
        ]
    )
    db.add(StampCollect(user_id=u_bear.id, album_name="云南手账册", title="大理古城纪念章", country="中国", city_name="大理", lat=25.69, lng=100.16, note="床单厂艺术区盖章"))
    db.commit()
    _seed_extra_users_and_chats(db)
