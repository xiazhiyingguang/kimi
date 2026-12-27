# WanderPop Supabase Edge Functions（M2 / M4 / M5 / M6 / M7）

本目录保存与当前线上 Supabase 项目同步的 5 个 Edge Functions 源码，供队友 Review、协作修改或部署到自有 Supabase 项目。

## 函数清单

| 函数名 | `verify_jwt` | 职责 | 依赖 Vault 密钥 |
| --- | --- | --- | --- |
| `buddy-auth` | `false` | 注册（含默认偏好/记忆/群聊/串门卡片初始化）、登录、Refresh Token 续期 | 无（使用内建 `SUPABASE_SERVICE_ROLE_KEY`） |
| `lbs-proxy` | `true` | 腾讯位置服务代理：全国 POI 搜索、逆地理编码、驾车/步行/公交算路（含 7 天共享 `route_cache`）、视口 45m 聚点 | `tencent_map_web_key` |
| `social-engine` | `true` | 发起私聊、创建/重命名/拉人群聊、消息持久化与跨账号真人私信镜像 | 无 |
| `planner-engine` | `true` | M7.1 多约束智能排程（`generate`）、M7.2 可解释行程体检判官（`audit`）、M7.3 毫秒级单日局部修复（`repair`，锁定其余天数） | 无 |
| `ai-engine` | `true` | M6 DeepSeek 官方 API 集成：SSE 流式宠物/试聊对话（`chat`）、攻略解析+腾讯真坐标补全（`parse_guide`）、双宠串门卡片生成（`visit_generate`）、碎碎念记忆提炼（`extract_memories`） | `deepseek_api_key`、`tencent_map_web_key` |

## 密钥安全配置（Supabase Vault）

请勿将任何 API Key 写入源码或客户端。在自己的 Supabase SQL Editor 中写入 Vault：

```sql
select vault.create_secret('<你的腾讯WebServiceAPI Key>', 'tencent_map_web_key', 'Tencent LBS WebServiceAPI Key');
select vault.create_secret('<你的DeepSeek API Key>', 'deepseek_api_key', 'DeepSeek Official API Key');
```

## 使用 Supabase CLI 部署

```bash
supabase functions deploy buddy-auth --no-verify-jwt
supabase functions deploy lbs-proxy
supabase functions deploy social-engine
supabase functions deploy planner-engine
supabase functions deploy ai-engine
```


## Agent 社交升级部署

先在目标 Supabase 项目执行 [20261226163252_agent_social_matching_dialogue_icebreaker.sql](migrations/20261226163252_agent_social_matching_dialogue_icebreaker.sql) 与 [20261226164540_optimize_agent_social_rls_policies.sql](migrations/20261226164540_optimize_agent_social_rls_policies.sql)，再部署以下两个函数：

```bash
supabase functions deploy ai-engine
supabase functions deploy social-engine
```

迁移为串门卡片保存匹配维度、三轮分身交流和来访信息，为真人会话保存双宠破冰简报，并限制客户端只能读取本人的串门卡片及更新状态。来访日志由服务端过滤后返回。

契合度使用目的地 35 分、日期重叠 20 分、旅行节奏 20 分、雷区 15 分和旅行兴趣 10 分。未确认的信息不获得对应分数；未明确开放试聊和存在明确或高风险雷区冲突的用户会被筛除。行程绑定要求存在同目的地计划。严格把关模式要求至少 45 分。历史卡片保留为历史记录。

本地可执行匹配算法和 Edge 交互回归测试（Node.js 24，交互测试使用内存数据库与模型响应模拟）：

```bash
node --test supabase/functions/ai-engine/matching.test.ts supabase/tests/agent-social.integration.test.mjs
```

### 线上部署与验收（2026-12-27 北京时间）

- 生产项目 wanderpop：`yexhjqpmdkttjibqhdgh`。
- 两份迁移已登记，`ai-engine` v7、`social-engine` v3 已部署并核验源码一致，JWT 校验保留。
- 最终双账号真实接口测试 21 项全部通过，见 [验收记录](tests/live-agent-social-9d60c9454f.json)。
- 第一轮与第二轮的四个临时账号、关联记录及测试地点已清理；生产用户、串门卡片、会话数量恢复至验收前的 16、8、13。
- 移动端 APK 由用户自行安装，实机 UI 尚未重新验证。
