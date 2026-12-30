<div align="center">

<img src="docs/readme/hero.svg" alt="eSIM 管家：让每一张卡，都活着" width="100%">

<br>

![Android](https://img.shields.io/badge/Android-10%2B-73D7A4?style=for-the-badge&logo=android&logoColor=white&labelColor=101113)
![Kotlin](https://img.shields.io/badge/Kotlin-2.2-F4F4F4?style=for-the-badge&logo=kotlin&logoColor=white&labelColor=101113)
![Compose](https://img.shields.io/badge/Compose%20Multiplatform-Material%203-F4F4F4?style=for-the-badge&logo=jetpackcompose&logoColor=white&labelColor=101113)
![Cloudflare](https://img.shields.io/badge/Cloudflare-Workers%20%2B%20D1-F0B35A?style=for-the-badge&logo=cloudflare&logoColor=white&labelColor=101113)

**手里的 eSIM 和 SIM 越多，越容易忘掉哪张快过期。**<br>
eSIM 管家记住每张卡的保号规则，算好日子，在它失效前提醒你。

[功能](#功能) · [架构](#架构) · [部署 Worker](#部署-worker) · [Android 构建](#android-构建) · [安全设计](#安全设计) · [文档](#文档)

</div>

<br>

<img src="docs/readme/showcase.png" alt="看板、卡片详情与三路提醒的界面示意" width="100%">

<p align="center"><sub>界面示意，按 App 实际设计绘制，卡片均为示例数据</sub></p>

## 功能

<table>
<tr>
<td width="50%" valign="top">

### ⏳ 五种保号规则
每家运营商的规矩都不一样，一张卡可以同时挂多条规则，App 会选出最该处理的那条。

</td>
<td width="50%" valign="top">

### 🔔 三路提醒
手机推送、Telegram、邮件发送同一批内容。到期前 7 天起每天 3 次；充值和活动类规则逾期后，30 天内每天再提醒 1 次。

</td>
</tr>
<tr>
<td valign="top">

### ☁️ 自动同步
离线照常使用，改动先存本机。联网后自动上传，失败会按间隔重试，杀掉进程也能补传。

</td>
<td valign="top">

### 🔐 加密备份
用口令加密后导出。导入时可以只补回缺失的数据，也可以用备份覆盖云端，确认前会显示影响条数。

</td>
</tr>
<tr>
<td valign="top">

### 📡 SIM 实况
读取手机当前启用的 SIM 和 eSIM，与档案对照，没建档的可以一键建档。

</td>
<td valign="top">

### ✉️ 转发邮件建卡（暂时停用）
把订单邮件转发到专属地址，自动生成一张待补全的草稿卡。该功能正在加固，目前 Worker 会直接退回收到的邮件；邮件提醒不受影响。

</td>
</tr>
</table>

另外还有充值分档续期、多币种费用记录、绑定关系管理、打卡撤销和号码归档。

### 规则一览

| 规则 | 适合什么卡 | 怎么续命 |
|:--|:--|:--|
| **活动保活** | 每隔一段时间要用一次 | 打电话、发短信或用流量后打卡 |
| **充值续期** | 充值才延长有效期 | 按充值金额对应的档位续期 |
| **余额下限** | 余额不能低于某个数 | 充值，或更新余额 |
| **一次性有效期** | 旅行卡、短期套餐 | 不可续期，用完即止 |
| **启用截止** | 买了还没激活 | 在截止日前启用 |

## 架构

<img src="docs/readme/architecture.svg" alt="架构图：App 与 Cloudflare 双向同步，定时任务通过手机推送、Telegram 和邮件发送提醒" width="100%">

**离线优先**：界面只读写本地库，没有网络也能完整使用。<br>
**同步规则**：每条记录以最后修改时间为准，删除和撤销以标记形式同步，旧数据不会让它们复活。<br>
**推送兜底**：实时推送没送到时，App 还会定时拉取提醒。

| 部分 | 技术 |
|:--|:--|
| 客户端 | Kotlin Multiplatform · Compose Multiplatform · Room 3（KMP）· Ktor · WorkManager · FCM（可选） |
| 服务端 | TypeScript · Cloudflare Workers · D1 · Cron Triggers · Email Routing / Email Sending（可选） |
| 测试 | kotlin.test · JUnit · Robolectric · Bun Test |

## 部署 Worker

### 推荐：Fork + Cloudflare 连接 Git 仓库

1. 点本仓库右上角 **Fork**，把仓库复制到自己的 GitHub 账号。
2. 打开 Cloudflare 控制台 → **Workers & Pages → Create → Import a repository**，选择你 fork 的仓库。
   - **Worker 名称**填 `esimkeeper-api`，必须与 `worker/wrangler.toml` 里的 `name` 一致。
   - **根目录**填 `worker`。
   - **构建命令**留空。
   - **部署命令**填 `bun run deploy`。
3. 保存并部署。首次部署会自动创建并绑定 D1 数据库；`wrangler.toml` 故意不写 `database_id`。据 [Cloudflare 官方说明](https://developers.cloudflare.com/changelog/post/2025-10-24-automatic-resource-provisioning/)：自动创建的 D1 等资源在后续部署中会保持绑定，即使配置文件里不写资源 ID。数据库表由 Worker 在首次请求时自动创建和升级，不需要手动执行迁移命令。
4. 部署完成后，到 **Worker → 设置 → 变量和机密** 添加运行时 **Secret** `API_TOKEN`（至少 32 个字符，可用 `openssl rand -hex 32` 生成）。注意是「变量和机密」，不是「构建变量和机密」。
5. 打开 Worker 地址（`https://esimkeeper-api.<你的子域>.workers.dev/`），确认状态页的「数据库表」和「API_TOKEN」都已就绪。
6. 安装 App 后，在「设置 → 云同步」填写 Worker 地址和同一个 `API_TOKEN`，点「连接测试」。

**升级只需同步 fork：**

1. 打开你的 GitHub fork，点 **Sync fork → Update branch**。
2. Cloudflare Workers Builds 会自动重新构建并部署。
3. 新版本 Worker 在首次请求时自动迁移表结构；打开状态页确认「数据库表」已就绪即可。不需要手动建库或运行 wrangler 迁移命令。

请不要修改 fork 里的文件（包括 `wrangler.toml`）；所有配置（API_TOKEN、通知通道、自定义域名等）都放在 Cloudflare 控制台，这样以后 **Sync fork** 不会产生冲突。

**关于自定义域名（未在真实账号实测）：** 在 Worker → 设置 → 域和路由 绑定自定义域名。Cloudflare [配置文档](https://developers.cloudflare.com/workers/wrangler/configuration/#source-of-truth) 说明：如果 Wrangler 配置里没有 `route`/`routes` 字段，就可以只在控制台管理路由（文档建议同时设置 `workers_dev = false`）。本仓库保留 `workers_dev = true` 以提供默认的 `*.workers.dev` 地址，因此再次部署是否保留控制台绑定的自定义域名尚未实测；升级后请到控制台确认域名仍在。若只需要自定义域名，可把 `workers_dev` 改为 `false`，或使用 `wrangler.production.toml` 自行声明 routes。

**从旧版升级必须补 `SENDER_EMAIL`，否则邮件提醒停止**：旧版把发件人写死在代码里；新版读取 `SENDER_EMAIL`，未配置时会静默跳过邮件。升级后在 Cloudflare 控制台 → Worker → 设置 → 变量和机密 添加 `SENDER_EMAIL`（以及 `RECIPIENT_EMAIL`）。

### 快速试用：Deploy to Cloudflare 按钮

[![Deploy to Cloudflare](https://deploy.workers.cloudflare.com/button)][deploy]

[deploy]: https://deploy.workers.cloudflare.com/?url=https://github.com/wzc666/esim-keeper/tree/main/worker
[releases]: https://github.com/wzc666/esim-keeper/releases

> 按钮流程未经作者实测；按钮会复制出一个**独立仓库**，不能使用 **Sync fork** 跟进上游，只适合快速试用。已经用按钮部署的用户请保留原仓库，或按上面的推荐路径重新部署，不要在升级时再次点击按钮（会新建资源）。

### 命令行部署

需要 [Bun](https://bun.sh)、Node.js 22.12 或更高版本，以及 Cloudflare 账号：

```bash
cd worker
bun install --frozen-lockfile
bunx wrangler login
bun run deploy
bunx wrangler secret put API_TOKEN
```

- `bun run deploy` 只执行 `wrangler deploy`；首次部署会自动创建并绑定 D1，后续部署会在 Worker 首次请求时自动迁移表结构。
- 使用 `wrangler.production.toml` 时用 `bun run deploy:production`（等价于 `wrangler deploy --config wrangler.production.toml`），不再需要单独的迁移命令。
- 升级后同样需要检查 `SENDER_EMAIL`；使用 production 配置时在其中的 `[vars]` 设置。

可选变量（在 Cloudflare 控制台 → Worker → 设置 → 变量和机密 配置；`wrangler.toml` 已设 `keep_vars = true`）：

| 名称 | 类型 | 说明 |
|:--|:--|:--|
| `API_TOKEN` | Secret，必填 | App 与服务端共用，至少 32 个字符 |
| `TG_BOT_TOKEN` · `TG_CHAT_ID` | Secret，可选 | Telegram 提醒；两者都配置后才发送 |
| `FCM_SERVICE_ACCOUNT` | Secret，可选 | Firebase 服务账号 JSON，用于手机推送 |
| `RECIPIENT_EMAIL` | 变量，可选 | 接收提醒的邮箱，须为已验证目标地址 |
| `SENDER_EMAIL` | 变量，可选 | 发件地址，须属于已启用 Email Routing 或已 onboard Email Sending 的自有域名；**旧版升级后必须设置** |
| `EMAIL_ALLOWED_SENDERS` | 变量，可选 | 转发建卡暂时停用，目前不生效 |

**可选配置：**

- **邮件提醒**：配置 `SENDER_EMAIL`、`RECIPIENT_EMAIL`。转发建卡暂时停用，已添加的 Email Routing → Worker 规则可以先删除。仅启用 Email Routing 的域名也可以发往已验证目标地址（亦支持 onboard Email Sending）；配置不完整时 Worker 会静默跳过邮件。`[[send_email]]` binding 默认保留，不影响未接入邮件域名的账号部署。
- **自定义域名**：在 Cloudflare Dashboard 给 Worker 绑定自定义域名，或把 `routes` 写进不提交的 `worker/wrangler.production.toml`。
- **Production 配置**：复制 `worker/wrangler.production.toml.example` 为 `worker/wrangler.production.toml`（已被 `.gitignore` 忽略），填入自己的域名与 D1 信息，在 `worker/` 下用 `bun run deploy:production` 部署（文件缺失会直接失败，不会回退到通用配置）。example 默认 `workers_dev = false`，并带有邮件变量占位值。
- **FCM 推送**：在 Firebase 创建 Android 应用，把 `google-services.json` 放到 `android/app/google-services.json`（不提交），把服务账号 JSON 写入 `FCM_SERVICE_ACCOUNT` Secret，然后重新编译 APK。

本地开发：

```bash
cd worker
cp .dev.vars.example .dev.vars       # 仅含 API_TOKEN 占位值，替换为 openssl rand -hex 32（或密码管理器生成 32 位以上随机字母数字）
bun run dev                          # http://localhost:8787/（首次请求自动迁移本地 D1）
```

**如实说明：**

- `*.workers.dev` 域名在中国内地可能不可达或被污染，需要时请绑定自定义域名。
- 今后公开发布的 APK **不会**附带 Firebase 配置，收不到自建 Worker 的 FCM 实时推送；App 仍会每 2 小时轮询拉取提醒，也可以依赖 Telegram / 邮件通道。需要 FCM 时请用你自己的 Firebase 项目编译。
- 云同步、Telegram、邮件、FCM 都是可选的；不配置云端时 App 本地功能照常可用。
- 推荐路径与自动迁移已在单元测试后验证；未在真实 Cloudflare 账号做端到端实测，如遇问题请按「命令行部署」或查看 Worker 日志。

### Android 构建

需要 JDK 17 和 Android SDK 35（`compileSdk = 35`；`targetSdk` 34、`minSdk` 29 保持不变）：请自行设置 `JAVA_HOME`（指向 JDK 17）和 `ANDROID_HOME`（Android SDK 路径，需包含 `platforms;android-35`），或在仓库根目录的 `local.properties` 中写入 `sdk.dir=/path/to/Android/sdk`。服务地址留空时 App 可离线使用且不发起网络请求；也不需要 `google-services.json` 即可构建、启动和离线使用。

工程使用 Kotlin Multiplatform + Compose Multiplatform：`shared/` 为共享模块（`commonMain` 领域/数据/界面/平台接口，`androidMain` 平台实现；`commonTest` 纯逻辑测试，`androidUnitTest` Robolectric 集成测试），`android/app/` 为 Android 薄壳（`MainActivity`、`AndroidAppGraph`、WorkManager/FCM/SIM/通知与 Android 资源）。以下命令在**仓库根目录**执行：

```bash
./gradlew :shared:testDebugUnitTest :android:app:testDebugUnitTest    # 单元测试
./gradlew :android:app:assembleDebug        # 构建安装包
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```

目前还没有发布公开版签名 APK，请先按上面的命令自行编译；发布后会放在 [GitHub Releases][releases]。**公开版与自行编译版的签名不同，不能互相覆盖安装；换装前请先在 App 中导出加密备份，再卸载重装。**

可选的 Firebase 推送：把 `google-services.json` 放到 `android/app/google-services.json` 后重新构建，Gradle 会自动应用 `com.google.gms.google-services` 插件；没有该文件时插件跳过，所有 FCM 调用安全跳过，轮询提醒照常。维护者发布签名 APK 的流程见 [CONTRIBUTING](CONTRIBUTING.md)。

## 安全设计

- **备份加密**：AES-256-GCM，密钥由口令（至少 10 位）经 PBKDF2-HMAC-SHA256 迭代 600,000 次得出。口令不会保存，忘记后无法恢复。旧版备份仍可导入；新备份不能用旧版 App 导入。
- **接口保护**：除状态页与健康检查外，所有接口都要验证 Token，并按 IP 限流；状态页与健康检查也受限流保护。
- **状态页**：`GET /` 只显示各项是否配置（数据库表、API_TOKEN、Telegram、FCM、邮件），不输出任何值、长度、邮箱、卡片数据或错误原文。
- **邮件录入**：暂时停用，Worker 不读取内容并直接退信。
- **提醒内容**：只包含卡名和到期状态，不含手机号与 ICCID。
- **系统备份**：`API_TOKEN` 不进入 Android 系统备份和换机迁移，换机后需重新填写；卡片等本地数据仍会随系统备份。
- **密钥管理**：服务端密钥存放在 Cloudflare Secrets，不进入代码仓库；`google-services.json`、`.dev.vars`、`worker/wrangler.production.toml` 均已忽略。

## 项目结构

```text
esim-keeper
├── shared/      Kotlin Multiplatform + Compose Multiplatform 共享模块
│   └── src/
│       ├── commonMain/kotlin/…/esimkeeper/
│       │   ├── domain/    规则引擎、充值计算、同步对账
│       │   ├── data/      本地库（Room 3 KMP）、云同步（Ktor）、备份、通知模型
│       │   ├── ui/        看板、详情、录入、费用、设置（Compose Multiplatform）
│       │   └── platform/  平台接口（expect/actual）
│       ├── androidMain/   Android 平台实现（加密、HTTP 引擎、数据库驱动、偏好存储）
│       ├── commonTest/    纯逻辑单元测试（kotlin.test）
│       └── androidUnitTest/ Robolectric 数据库/同步/备份集成测试
├── android/     Android 薄壳模块
│   └── app/src/main/java/…/esimkeeper/
│       ├── MainActivity.kt、AndroidAppGraph.kt、EsimApp.kt
│       └── data/          WorkManager、FCM、SIM 读取、通知等 Android 专属实现
├── worker/      Cloudflare Worker：接口、状态页、定时提醒
│   └── src/migrations.ts  D1 迁移（唯一 schema 来源，运行时自动执行）
├── docs/        图标规范与 README 图片
└── .github/     CI：Worker 测试/类型检查/dry-run，Android 单测与构建；tag 触发的签名 APK 草稿 Release
```

## 文档

[图标规范](docs/branding.md) · [贡献与发版](CONTRIBUTING.md) · [安全策略](SECURITY.md)

## 许可证

本项目采用 [MIT License](LICENSE)。

<br>

<div align="center">
<img src="docs/branding/ic_launcher_512.png" width="72" alt="eSIM 管家图标">

**保号，就是不让卡死掉。**
</div>
