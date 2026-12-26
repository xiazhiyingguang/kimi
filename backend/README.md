# WanderPop 后端服务（FastAPI + SQLAlchemy 2.0 + WebSocket + SSE）

面向**多人互动旅行社交 + 行程规划 + AI 搭子**的完整后端实现，默认支持 **SQLite 零配置本地启动**，同时提供 **Docker Compose + PostgreSQL 16 (PostGIS)** 一键生产部署。

## 核心后端能力清单（共 18 张表、40+ 接口）

1. **账号、资料与好友足迹（`/api/v1/auth`）**
   - 注册/登录（PBKDF2-SHA256 哈希 + HS256 JWT）、个人资料与旅行偏好更新、好友关注/取关、城市足迹点亮与**好友共同足迹共鸣查询**。
2. **地图社交广场与一键抄作业（`/api/v1/plaza`）**
   - `GET /api/v1/plaza/map`：支持地图视野矩形（`min_lat/max_lat/min_lng/max_lng`）空间查询、风格标签、城市搜索、热门/最新/最多抄作业排序。
   - 点赞、收藏、**`POST /api/v1/plaza/trips/{id}/fork` 一键抄作业**（深拷贝行程 + 所有日程节点 + 清单，并保留原作者署名与统计计数）。
3. **行程管理、排期、版本快照与算路缓存（`/api/v1/trips`）**
   - 行程 CRUD（带乐观锁 `expected_version` 防多人覆盖）、6 位邀请口令加入房间、成员角色权限（`OWNER / EDITOR / VIEWER`）、软删除回收站与恢复。
   - 15 类行程节点增删改与**批量拖拽重排**（支持跨天移动）。
   - **历史版本快照与一键回滚**。
   - **`POST /api/v1/trips/routes/calculate`**：服务端共享算路缓存（7 天 TTL，优先命中 `route_cache`，配置 `AMAP_WEB_KEY` 后直连高德路径规划 API）。
4. **多人实时协同（`/api/v1/trips/{id}/...` + `WS /ws/trips/{trip_id}`）**
   - **灵感投票池**：提议候选景点 → `UP / MAYBE / DOWN` 一人一票民主投票 → 高票一键转入第 N 天日程。
   - **评论留言**：支持行程级 / 节点级 / 候选点级评论与贴纸表情。
   - **多人分工打包清单**：支持指定负责人、勾选同步、内置 4 套出行模板（`general / island / plateau / abroad`）一键导入。
   - **WebSocket 行程房实时广播**：在线队友头像与查看天数同步（`MEMBER_PRESENCE`），以及所有编辑/投票/留言/记账变更自动实时推送给房间全员。
5. **社交扩展与旅行工具（`/api/v1/...`）**
   - **地点收藏夹** CRUD 与地点管理。
   - **多币种旅途记账 + AA 最小转账次数结算算法**：支持 11 种币种自动换算 CNY、平均/自定义分摊、分类统计及贪心债务化简转账清单。
   - **旅行日记 & 相册 EXIF 自动聚类**：传入照片时间与 GPS 坐标 + 常驻地，自动过滤日常照片并按时间间隔聚类成多场旅行日记草案。
   - **SnapCollect 印章/抠图贴纸收藏**（按国家/城市/集章册筛选）与**图片上传服务**（`/api/v1/uploads/image`）。
6. **AI 旅行搭子与游记解析（`/api/v1/ai`）**
   - **`POST /api/v1/ai/chat/stream`**：标准 SSE 流式多卡片协议（`thinking` / `text_delta` / `poi_list_card` / `journey_plan_card` / `choices_card` / `done`），填入 `LLM_API_KEY` 即无缝切换真实 OpenAI 兼容大模型（DeepSeek / 通义千问 / OpenAI 等）。
   - **`POST /api/v1/ai/parse-link`**：粘贴游记文本或链接自动抽取结构化 POI 列表。
   - 会话历史持久化 + `ai_added_places` 推荐地点已入行程状态追踪。

## 本地快速启动

```powershell
cd d:\code\kimi\WanderPop\backend
python -m venv .venv
.\.venv\Scripts\Activate.ps1
pip install -r requirements.txt
uvicorn app.main:app --host 0.0.0.0 --port 8000 --reload
```

启动后访问交互式 API 文档（Swagger UI）：`http://127.0.0.1:8000/docs`  
预置演示账号：`bear` / `peach` / `fox` / `mochi`，统一密码：`password123`，演示行程房口令：`DALI88`。

## Docker Compose 一键部署（PostgreSQL + PostGIS）

```powershell
cd d:\code\kimi\WanderPop\backend
docker compose up -d --build
```
