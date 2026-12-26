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
