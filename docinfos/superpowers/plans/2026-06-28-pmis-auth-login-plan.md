# PMIS 账号登录 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 在 `backend` + `frontend` 实现 PMIS 工号密码登录（不落本地用户表），未登录默认访客可用；登录后下发 `userId`（工号）与 `userCode`（`account_ad` 中 `.` → `dot`）。

**Architecture:** 新建 `backend/modules/auth/`，Java 移植 ChatBI `PmisRest`（REST `API_LoginCheck` + `API_Search_ygzh` / `API_Search_ygxx` 单查）；验密成功后内存组装 `AuthUserProfile`，HttpOnly Cookie 存 `userId`；前端 `useUserStore` 扩展登录态并驱动 doppel 注册；企微扫码仅 P1 预留路由。

**Tech Stack:** Spring Boot 3.4.5, Java 17, Vue 3, Pinia, PMIS LBREST（参考 `ihs_chatbi/chat-bi/backend/src/pmis/PmisRest.ts`）

**身份映射（已定稿）：**

| 字段 | 规则 | 示例（工号 8432） |
|------|------|-------------------|
| `userId` | PMIS `userid` | `8432` |
| `userCode` | PMIS `account_ad`，全局 `.` → `dot` | `l.xl` → `ldotxl` |
| `username` | 登录表单工号（= `userid`） | `8432` |
| `displayName` | 员工 `API_Search_ygxx.username` | `李晓磊` |
| `pmisId` | `accountid`（可选） | `11937` |

**不做：** 读写 `chatbi_user` / `agentcc_users`；改 `chatmsg`；P0 企微扫码完整实现。

---

## File Structure

### Backend 新增

| 文件 | 职责 |
|------|------|
| `backend/.../modules/auth/config/AuthProperties.java` | `agentic.auth.*`、`agentic.pmis.*` 配置绑定 |
| `backend/.../modules/auth/pmis/PmisRestClient.java` | LBREST session、lbQuery、adLogin |
| `backend/.../modules/auth/pmis/PmisRecordParser.java` | REST records → `Map<String,String>` |
| `backend/.../modules/auth/pmis/PmisProfileClient.java` | 按工号查 ygzh + ygxx |
| `backend/.../modules/auth/util/UserCodeNormalizer.java` | `account_ad` → `userCode` |
| `backend/.../modules/auth/dto/AuthLoginRequest.java` | `{ username, password }` |
| `backend/.../modules/auth/dto/AuthUserProfile.java` | 登录态 Profile DTO |
| `backend/.../modules/auth/dto/AuthMeResponse.java` | `{ loggedIn, guest, profile }` |
| `backend/.../modules/auth/service/AuthService.java` | login / me / logout / guest |
| `backend/.../modules/auth/service/AuthCookieService.java` | Cookie `lx_uid` 读写 |
| `backend/.../modules/auth/controller/AuthController.java` | `/api/auth/*` |
| `backend/src/test/.../UserCodeNormalizerTest.java` | userCode 单元测试 |
| `backend/src/test/.../AuthServiceTest.java` | Mock PMIS 的登录流程测试 |

### Backend 修改

| 文件 | 修改 |
|------|------|
| `backend/src/main/resources/application.properties` | 默认 auth/pmis 配置项 |
| `backend/src/main/resources/application-dev.properties` | PMIS 连接（对齐 ChatBI `chatbi.env`） |
| `backend/.../config/AgenticWebConfig.java` | CORS 增加 `/api/**` |

### Frontend 新增

| 文件 | 职责 |
|------|------|
| `frontend/src/types/auth.ts` | `AuthUserProfile`、`AuthMeResponse` |
| `frontend/src/api/authApi.ts` | login / me / logout |
| `frontend/src/pages/LoginPage.vue` | 工号 + 密码表单 |

### Frontend 修改

| 文件 | 修改 |
|------|------|
| `frontend/src/stores/user.ts` | `loggedIn`、`displayName`、`profile`、`fetchMe`、`applyLogin`、`logout` |
| `frontend/src/router/index.ts` | `/login` 路由；可选 guest 守卫 |
| `frontend/src/components/shell/ShellSidebar.vue` | 真实用户展示 + 登录/退出 |
| `frontend/src/main.ts` | 启动时 `userStore.fetchMe()` |
| `frontend/.env` | 注释说明访客默认值 |

---

### Task 1: Auth 配置与 userCode 规范化

**Files:**
- Create: `backend/src/main/java/com/winning/ihs/agentic/modules/auth/config/AuthProperties.java`
- Create: `backend/src/main/java/com/winning/ihs/agentic/modules/auth/util/UserCodeNormalizer.java`
- Create: `backend/src/test/java/com/winning/ihs/agentic/modules/auth/util/UserCodeNormalizerTest.java`
- Modify: `backend/src/main/resources/application.properties`
- Modify: `backend/src/main/resources/application-dev.properties`

- [ ] **Step 1: 写失败测试**

```java
package com.winning.ihs.agentic.modules.auth.util;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UserCodeNormalizerTest {
    @Test
    void replacesDotWithDotLiteral() {
        assertEquals("ldotxl", UserCodeNormalizer.fromAccountAd("l.xl"));
    }

    @Test
    void replacesAllDots() {
        assertEquals("adotbdotc", UserCodeNormalizer.fromAccountAd("a.b.c"));
    }

    @Test
    void blankReturnsEmpty() {
        assertEquals("", UserCodeNormalizer.fromAccountAd(null));
        assertEquals("", UserCodeNormalizer.fromAccountAd("  "));
    }
}
```

- [ ] **Step 2: 运行测试确认 FAIL**

Run: `cd /Users/kami/workspace/ihs_agtjava/backend && mvn -Dtest=UserCodeNormalizerTest test`
Expected: FAIL — class not found

- [ ] **Step 3: 实现 UserCodeNormalizer + AuthProperties**

```java
// UserCodeNormalizer.java
public final class UserCodeNormalizer {
    private UserCodeNormalizer() {}
    public static String fromAccountAd(String accountAd) {
        if (accountAd == null || accountAd.isBlank()) return "";
        return accountAd.trim().replace(".", "dot");
    }
}
```

```java
// AuthProperties.java — @ConfigurationProperties(prefix = "agentic.auth")
public class AuthProperties {
    /** optional | required */
    private String mode = "optional";
    private Guest guest = new Guest();
    private Cookie cookie = new Cookie();
    // getters/setters
    public static class Guest {
        private String userId = "1776648119377593";
        private String userCode = "admin";
        private String displayName = "访客";
    }
    public static class Cookie {
        private String name = "lx_uid";
        private int maxAgeSeconds = 30 * 24 * 3600;
    }
}
```

```properties
# application.properties 追加
agentic.auth.mode=optional
agentic.auth.guest.user-id=1776648119377593
agentic.auth.guest.user-code=admin
agentic.auth.guest.display-name=访客
agentic.auth.cookie.name=lx_uid
agentic.auth.cookie.max-age-seconds=2592000

agentic.pmis.lbrest-base-url=https://weberp.winning.com.cn:8185
agentic.pmis.ws-user=sszhb
agentic.pmis.ws-password=
agentic.pmis.adlogin-use-rest=true
agentic.pmis.adlogin-timeout-ms=30000
agentic.pmis.adlogin-skip=false
```

```properties
# application-dev.properties 追加（密码放环境变量，勿提交明文）
agentic.pmis.ws-password=${PMIS_WS_PASSWORD:}
agentic.pmis.adlogin-skip=${PMIS_ADLOGIN_SKIP:false}
```

- [ ] **Step 4: 运行测试 PASS**

Run: `cd /Users/kami/workspace/ihs_agtjava/backend && mvn -Dtest=UserCodeNormalizerTest test`
Expected: BUILD SUCCESS

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/java/com/winning/ihs/agentic/modules/auth/ \
  backend/src/test/java/com/winning/ihs/agentic/modules/auth/ \
  backend/src/main/resources/application.properties \
  backend/src/main/resources/application-dev.properties
git commit -m "feat: 添加 auth 配置与 userCode 规范化工具"
```

---

### Task 2: PMIS REST 客户端（验密 + 单用户档案）

**Files:**
- Create: `backend/.../modules/auth/pmis/PmisRestClient.java`
- Create: `backend/.../modules/auth/pmis/PmisRecordParser.java`
- Create: `backend/.../modules/auth/pmis/PmisProfileClient.java`
- Create: `backend/.../modules/auth/pmis/PmisProperties.java`（或合并进 AuthProperties 的 nested `pmis`）

- [ ] **Step 1: 移植 PmisRestClient（对照 ChatBI）**

核心方法（Java 11+ HttpClient）：

```java
public class PmisRestClient {
    public boolean adLogin(String userId, String plainPassword) { /* API_LoginCheck, MD5 hex */ }
    public List<Map<String, String>> lbQuery(String objectName, Map<String, String> params) { /* /lbObject/query/ */ }
}
```

对照参考：
- `ihs_chatbi/chat-bi/backend/src/pmis/PmisRest.ts:124-143` — `adLoginRest`
- Session 获取：`ensureRestSession()` → `userService/login?userId&password`

- [ ] **Step 2: PmisRecordParser — 解析 REST records**

REST 返回 `records` 可能是 `List<List<Object>>` 或带 `values` 的对象；同时读 `metaData.colInfo[].label` 映射列名（小写），与 ChatBI `PmisClient.parseQueryResult` 行为对齐。

- [ ] **Step 3: PmisProfileClient — 按工号查档案**

```java
public Optional<PmisRawProfile> fetchByUserId(String userId) {
    var accountRows = rest.lbQuery("API_Search_ygzh", Map.of(
        "Pcxlx", "1", "Pgh", userId));
    var staffRows = rest.lbQuery("API_Search_ygxx", Map.of(
        "Pcxlx", "1", "Pgh", userId));
    // 取首条；account 必含 account_ad、userid、accountid、email
    // staff 含 username、tel、deptid、deptname
}
```

字段映射到 `PmisRawProfile`：`userid`, `accountAd`, `accountid`, `email`, `displayName`, `phone`, `deptId`, `deptName`.

- [ ] **Step 4: 本地冒烟（需 PMIS 网络）**

Run: 启动 backend 后可用临时 `@SpringBootTest` 或 main-method 脚本调用 `adLogin("8432", pwd)` + `fetchByUserId("8432")`（密码从环境变量读取，勿写进代码库）。

Expected:
- `adLogin` → true
- `accountAd` → `l.xl`
- `UserCodeNormalizer.fromAccountAd("l.xl")` → `ldotxl`

- [ ] **Step 5: Commit**

```bash
git commit -m "feat: 添加 PMIS REST 验密与用户档案查询客户端"
```

---

### Task 3: AuthService + Cookie + Controller

**Files:**
- Create: `backend/.../modules/auth/dto/*.java`
- Create: `backend/.../modules/auth/service/AuthCookieService.java`
- Create: `backend/.../modules/auth/service/AuthService.java`
- Create: `backend/.../modules/auth/controller/AuthController.java`
- Create: `backend/src/test/.../AuthServiceTest.java`
- Modify: `backend/.../config/AgenticWebConfig.java`

- [ ] **Step 1: 写 AuthService 失败测试（Mock PMIS）**

```java
@Test
void loginSuccessBuildsProfile() {
    when(pmisRest.adLogin("8432", "pwd")).thenReturn(true);
    when(pmisProfile.fetchByUserId("8432")).thenReturn(Optional.of(raw("l.xl", "8432", "11937", "李晓磊")));
    var profile = authService.login("8432", "pwd");
    assertEquals("8432", profile.userId());
    assertEquals("ldotxl", profile.userCode());
    assertEquals("李晓磊", profile.displayName());
}
```

- [ ] **Step 2: 实现 AuthUserProfile 组装**

```java
public record AuthUserProfile(
    String userId,
    String userCode,
    String username,
    String displayName,
    String phone,
    String email,
    String deptId,
    String deptName,
    String pmisId,
    String accountAd
) {}
```

```java
// AuthService.login
public AuthUserProfile login(String username, String password) {
    String userId = username.trim();
    if (authProperties.getPmis().isAdloginSkip()) {
        // 仅 dev：跳过 PMIS，userCode = userId（或固定 admin）
    }
    if (!pmisRestClient.adLogin(userId, password)) {
        throw new AppException("用户名或密码错误");
    }
    var raw = pmisProfileClient.fetchByUserId(userId)
        .orElseThrow(() -> new AppException("PMIS 用户档案不存在"));
    if (!"1".equals(raw.status())) {
        throw new AppException("账号已停用");
    }
    String userCode = UserCodeNormalizer.fromAccountAd(raw.accountAd());
    if (userCode.isBlank()) {
        throw new AppException("PMIS account_ad 为空，无法生成 userCode");
    }
    return toProfile(raw, userCode);
}
```

- [ ] **Step 3: AuthCookieService + 端点**

```java
@RestController
@RequestMapping("/api/auth")
public class AuthController {
    @PostMapping("/login")
    public ApiResponse<AuthUserProfile> login(@Valid @RequestBody AuthLoginRequest req, HttpServletResponse res) {
        var profile = authService.login(req.username(), req.password());
        authCookieService.write(res, profile.userId());
        return ApiResponse.ok(profile);
    }

    @GetMapping("/me")
    public ApiResponse<AuthMeResponse> me(@CookieValue(value = "lx_uid", required = false) String uid) {
        return ApiResponse.ok(authService.me(uid));
    }

    @PostMapping("/logout")
    public ApiResponse<Void> logout(HttpServletResponse res) {
        authCookieService.clear(res);
        return ApiResponse.ok(null);
    }
}
```

`GET /api/auth/me` 行为：
- 有有效 Cookie → `loggedIn=true`，返回 PMIS Profile（Cookie 只存 userId；`/me` 可缓存 Profile 或每次再查 PMIS — **P0 选 Cookie+内存缓存 5min，避免每请求打 PMIS**）
- 无 Cookie 且 `mode=optional` → `loggedIn=false, guest=true`，返回 `AuthProperties.guest` 映射的 Profile
- `mode=required` 且无 Cookie → `loggedIn=false`（前端跳登录）

- [ ] **Step 4: 扩展 CORS**

```java
registry.addMapping("/api/**")
    .allowedOrigins("http://localhost:5173", "http://localhost:3700")
    .allowedMethods("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS")
    .allowedHeaders("*")
    .allowCredentials(true);
```

- [ ] **Step 5: 运行单元测试**

Run: `cd /Users/kami/workspace/ihs_agtjava/backend && mvn -Dtest=AuthServiceTest,UserCodeNormalizerTest test`
Expected: BUILD SUCCESS

- [ ] **Step 6: curl 验收**

```bash
# 登录（替换密码）
curl -c /tmp/lx.cookie -X POST http://127.0.0.1:5800/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"8432","password":"***"}'

# me
curl -b /tmp/lx.cookie http://127.0.0.1:5800/api/auth/me

# logout
curl -b /tmp/lx.cookie -X POST http://127.0.0.1:5800/api/auth/logout
```

Expected login data:
```json
{
  "userId": "8432",
  "userCode": "ldotxl",
  "username": "8432",
  "displayName": "李晓磊"
}
```

- [ ] **Step 7: Commit**

```bash
git commit -m "feat: 实现 PMIS 登录 API 与会话 Cookie"
```

---

### Task 4: 前端 auth API 与 user store

**Files:**
- Create: `frontend/src/types/auth.ts`
- Create: `frontend/src/api/authApi.ts`
- Modify: `frontend/src/stores/user.ts`

- [ ] **Step 1: 定义类型**

```typescript
// frontend/src/types/auth.ts
export interface AuthUserProfile {
  userId: string
  userCode: string
  username: string
  displayName: string
  phone?: string
  email?: string
  deptId?: string
  deptName?: string
  pmisId?: string
  accountAd?: string
}

export interface AuthMeResponse {
  loggedIn: boolean
  guest: boolean
  profile: AuthUserProfile
}
```

- [ ] **Step 2: authApi — credentials: 'include'**

```typescript
const BASE = '/api/auth'

export async function postAuthLogin(username: string, password: string): Promise<AuthUserProfile> {
  const res = await fetch(`${BASE}/login`, {
    method: 'POST',
    credentials: 'include',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  })
  // 解析 ApiResponse<AuthUserProfile>
}

export async function getAuthMe(): Promise<AuthMeResponse> { /* GET /me, credentials: 'include' */ }
export async function postAuthLogout(): Promise<void> { /* POST /logout */ }
```

- [ ] **Step 3: 扩展 useUserStore**

新增 state：`loggedIn`, `guest`, `displayName`, `profile`

```typescript
const AUTH_PROFILE_KEY = 'lx-auth-profile'

async function fetchMe() {
  const me = await getAuthMe()
  loggedIn.value = me.loggedIn
  guest.value = me.guest
  applyProfile(me.profile)
  return me
}

function applyProfile(p: AuthUserProfile) {
  setUserId(p.userId)
  setUserCode(p.userCode)
  displayName.value = p.displayName || p.username
  profile.value = p
  localStorage.setItem(AUTH_PROFILE_KEY, JSON.stringify(p))
}

async function applyLogin(username: string, password: string) {
  const p = await postAuthLogin(username, password)
  loggedIn.value = true
  guest.value = false
  applyProfile(p)
  await registerGitDspaceUser()
}

async function logout() {
  await postAuthLogout()
  loggedIn.value = false
  guest.value = true
  const me = await getAuthMe()
  applyProfile(me.profile)
}
```

**注意：** 访客态仍写 `lx-user-id` / `lx-user-code`（与现有 env 默认一致）；登录成功后覆盖为 PMIS 值。

- [ ] **Step 4: Commit**

```bash
git commit -m "feat: 前端 auth API 与用户 store 登录态"
```

---

### Task 5: LoginPage + 路由 + ShellSidebar

**Files:**
- Create: `frontend/src/pages/LoginPage.vue`
- Modify: `frontend/src/router/index.ts`
- Modify: `frontend/src/components/shell/ShellSidebar.vue`
- Modify: `frontend/src/main.ts`

- [ ] **Step 1: LoginPage.vue**

- 表单：工号（`username`）、密码
- 提交调用 `userStore.applyLogin`
- 成功 `router.replace('/session')`
- 错误展示后端 `message`（密码错误 / PMIS 超时）
- 样式对齐 Shell 主题（`@/theme/colors`）

- [ ] **Step 2: 路由**

```typescript
{ path: '/login', name: 'login', component: LoginPage },
// ShellLayout children 保持不变
```

可选：`mode=required` 时在 router beforeEach 检查 `loggedIn`（P0 默认 optional，不强制）。

- [ ] **Step 3: ShellSidebar 用户区**

替换硬编码「陈 / 15035162217」：

```vue
<div class="user-avatar">{{ avatarInitial }}</div>
<span class="user-name">{{ displayLabel }}</span>
<!-- 访客：显示「访客」+ 登录按钮；已登录：displayName + userId，菜单含退出 -->
```

```typescript
const userStore = useUserStore()
const avatarInitial = computed(() =>
  (userStore.displayName || userStore.profile?.username || '?').slice(0, 1))
const displayLabel = computed(() =>
  userStore.loggedIn
    ? `${userStore.displayName} (${userStore.userId})`
    : '访客 · 点击登录')
```

点击未登录 → `/login`；已登录 → 下拉「退出登录」→ `userStore.logout()`

- [ ] **Step 4: main.ts 启动拉 me**

```typescript
const userStore = useUserStore()
void userStore.fetchMe().catch(() => userStore.init())
```

- [ ] **Step 5: Commit**

```bash
git commit -m "feat: 登录页与侧栏用户展示"
```

---

### Task 6: 端到端验收

**Files:** 无新增

- [ ] **Step 1: 启动服务**

```bash
cd /Users/kami/workspace/ihs_agtjava/backend
mvn spring-boot:run -Dspring-boot.run.profiles=dev
# 另开终端
cd /Users/kami/workspace/ihs_agtjava/frontend && npm run dev
```

- [ ] **Step 2: 访客态**

浏览器打开 `http://127.0.0.1:5173/session`（或 frontend 实际端口）  
Expected：侧栏显示「访客」；`GET /api/auth/me` → `guest: true`, `userCode: admin`

- [ ] **Step 3: 登录态**

`/login` 输入工号 8432 + 密码  
Expected：
- 侧栏「李晓磊 (8432)」
- localStorage `lx-user-code` = `ldotxl`
- Network：`POST /api/git-dspace/register-user` body `{ userCode: "ldotxl", userId: "8432" }`
- `material/doppel/ldotxl/` 目录触发同步（若 git.dspace.enabled=true）

- [ ] **Step 4: 退出**

Expected：回到访客默认值；Cookie 清除

- [ ] **Step 5: 测试后清理端口**

```bash
kill $(lsof -ti:5800) 2>/dev/null || true
kill $(lsof -ti:5173) 2>/dev/null || true
```

- [ ] **Step 6: Commit（若有验收小修）**

```bash
git commit -m "fix: 登录联调问题修复"
```

---

### Task 7（P1 预留）: 企微扫码骨架

**Files:**
- Create: `backend/.../modules/auth/wework/WeworkAuthProperties.java`
- Create: `backend/.../modules/auth/controller/WeworkAuthController.java`（stub 501 或 disabled）

- [ ] **Step 1: 配置项占位**

```properties
agentic.auth.wework.enabled=false
agentic.auth.wework.corp-id=
agentic.auth.wework.agent-id=
```

- [ ] **Step 2: 路由占位（返回未启用）**

参考 ChatBI `AuthRoute.ts` wecom callback/exchange；P1 再实现 `userid` → PMIS `fetchByUserId` → 同 Profile 组装。

- [ ] **Step 3: Commit**

```bash
git commit -m "chore: 企微登录路由占位（P1）"
```

---

## 风险与决策

| 项 | 处理 |
|----|------|
| PMIS 不可达 | 30s 超时；dev 可 `PMIS_ADLOGIN_SKIP=true`（仅本地密码占位，勿用于生产） |
| `account_ad` 为空 | 登录失败并提示联系管理员 |
| Cookie 跨域 | 开发走 Vite proxy `/api`；生产同域部署；CORS `allowCredentials` 已开 |
| `/me` 频繁查 PMIS | P0：登录响应写 full profile；`/me` 仅读 Cookie userId + 短 TTL 内存缓存 |
| doppel 目录迁移 | 旧 `admin` 访客仓与 `ldotxl` 用户仓分离；登录用户首次 register-user 触发 clone |

## Self-Review

| 需求 | 对应 Task |
|------|-----------|
| PMIS 验密不落库 | Task 2–3 |
| userId = userid | Task 3 Profile 组装 |
| userCode = account_ad, `.` → `dot` | Task 1 + Task 3 |
| 访客 optional | Task 3 `/me` + Task 4 store |
| 不读 agentcc_users | 全计划无 DB 用户表 |
| 企微 P1 | Task 7 |
| ShellSidebar 真实用户 | Task 5 |
| doppel register | Task 4 applyLogin |

无 TBD/占位步骤；类型名 `AuthUserProfile` 前后端一致。

---

**Plan complete and saved to `docinfos/superpowers/plans/2026-06-28-pmis-auth-login-plan.md`.**

**Two execution options:**

1. **Subagent-Driven（推荐）** — 按 Task 1→6 分派子 agent，每 Task 完成后 review  
2. **Inline Execution** — 本会话按 Task 顺序直接实现，Task 3 完成后 curl 验收，Task 6 浏览器验收

**Which approach?**
