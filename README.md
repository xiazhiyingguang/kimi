# WanderPop · 多人旅行社交与空间地图探索 App

**WanderPop** 是一款纯 Android 客户端（Kotlin + Jetpack Compose + 高德 3D 地图 SDK）与 Python 后端（FastAPI + SQLAlchemy 2.0 + SQLite + DeepSeek 代理）协同构建的多人旅行社交与协同规划应用。

## 核心亮点

### 1. 探索广场 · 四层空间地图引擎（`SpatialMapEngine` + `SpatialExploreMapView`）
- **三级缩放 LOD**：
  - 全国视角（`zoom < 8.5`）：城市热力气泡（圆形实景缩略图 + 城市名 + 帖数胶囊），点击丝滑飞入。
  - 城市商圈视角（`8.5 ≤ zoom < 13.5`）：3D 双层商圈聚合卡片，点击进入街区。
  - 街区探索视角（`zoom ≥ 13.5`）：多彩小店/景点/机位悬浮卡片。
- **社交加权 + 屏幕空间 AABB 防重叠**：根据好友打卡、点赞/收藏热度动态排序，高优地点展全卡片，重叠邻近小店优雅降级为彩色可点微圆点，双指放大自动展开。
- **同地多帖聚合与 45m 自动归并（Snap-to-Spot）**：同一物理地点有多位旅友发帖时渲染 3D 层叠卡片与「N篇」角标，点击抽屉可横向翻看该地所有帖子。
- **小红书式多图图文发帖**：支持 1~9 张相册选图，后端自动调用 DeepSeek 扫描正文提取打卡推荐，一键「加入我的行程」。

### 2. 多人协同行程房（`TripListScreen` + `TripRoomScreen`）
- 真实高德路线地图、15 类行程节点管理、房间邀请码加入、队友候选地点投票池、分工清单与多币种 AA 记账结算。

### 3. 社交聊天（`SocialScreen` + `UserProfileDetailScreen`）
- 仿微信体验的单聊 / 群聊、群成员管理与邀请拉群、位置/行程/收藏卡片分享、聊天记录搜索与置顶/免打扰。
- 点击任意旅友头像 0ms 瞬开个人主页，查看其足迹地图与发布的帖子。

### 4. AI 旅行搭子（`AiCompanionScreen`）
- 后端代理 DeepSeek 流式 SSE 对话（前端零密钥暴露），支持流式多卡片输出（推荐地点卡、完整多日行程草案一键入房）与游记链接/正文一键解析。

### 5. 个人中心与足迹（`ProfileScreen`）
- 关注 / 点赞 / 收藏 / 足迹统一管理、个人足迹地图、自定义相册头像、标准注册登录与真实位置权限设置。

---

## 目录结构

```text
.
├── android/                  # 纯 Android 客户端 (Kotlin 2.0 + Jetpack Compose + AMap 3D SDK + Room)
│   ├── app/src/main/java/    # 探索地图引擎、行程房、社交聊天、AI搭子、个人中心、网络与本地数据库
│   └── local.properties.example
└── backend/                  # Python 后端 (FastAPI + SQLAlchemy 2.0 + SQLite + DeepSeek Proxy)
    ├── app/api/              # auth / trips / spots(空间地图多帖) / chats / ai / social / routes / ledger
    ├── app/models/           # SQLAlchemy ORM 关系表 (spots, posts, post_comments, users, trips, chats...)
    ├── app/services/         # DeepSeek AI 服务、种子数据初始化、算路与 AA 结算算法
    ├── tests/                # 端到端集成测试
    └── .env.example
```

---

## 快速启动

### 1. 启动后端（FastAPI + SQLite）
```powershell
cd backend
python -m venv .venv
.\.venv\Scripts\pip install -r requirements.txt
copy .env.example .env
# 在 .env 中填入你的 LLM_API_KEY (DeepSeek) 与 AMAP_WEB_KEY
.\.venv\Scripts\python -m uvicorn app.main:app --host 127.0.0.1 --port 8000
```
首次启动会自动创建 `wanderpop.db` 并灌入示例用户、聊天室、行程房以及覆盖全国 5 城 / 22 处地点 / 35 篇多帖的空间探索数据。

### 2. 编译运行 Android 客户端
```powershell
cd android
copy local.properties.example local.properties
# 在 local.properties 中填入本机 sdk.dir 与高德 Android Key (amap.api.key)
gradle assembleDebug
adb reverse tcp:8000 tcp:8000
adb install -r app\build\outputs\apk\debug\app-debug.apk
```
