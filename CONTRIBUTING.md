# Contributing

欢迎提交 Issue 和 Pull Request。

## 开发前

- Android：JDK 17 + Android SDK 35（需安装 `platforms;android-35`），在仓库根目录执行 `./gradlew :shared:testDebugUnitTest :android:app:testDebugUnitTest :android:app:assembleDebug`
- Worker：Bun，`cd worker && bun install --frozen-lockfile && bun test && bun run typecheck`
- 提交前请确保上述检查通过，并保持改动聚焦。

## 不要提交

以下文件已被 `.gitignore` 忽略，也不应出现在 PR 或 Issue 中：

- `worker/.dev.vars`（本地 Secret）
- `worker/wrangler.production.toml`（个人线上域名 / D1 ID）
- `google-services.json`（个人 Firebase 工程配置）
- 任何 Firebase 服务账号 JSON、Token、真实邮箱或电话号码

## 代码风格

- 跟随即有实现与命名风格；注释与界面文案以中文为主。
- 行为变更请补充对应的单元测试；不要为了通过测试而放宽既有安全校验。
- 不修改 Room 数据库版本或同步协议，除非同时更新服务端迁移与文档。

## 维护者发布 Android 签名版

发布由 `.github/workflows/release.yml` 在推送 `v*` 标签时自动完成：先在没有密钥的 job 里检查标签与 `versionName` 一致、跑单测、构建未签名 APK；再由独立的签名 job 从 Secrets 还原 keystore、用 `apksigner` 签名并校验、生成 SHA-256，并创建**草稿** Release。Actions 一律锁定到 commit SHA，升级时请同时更新 SHA 与版本注释。请检查草稿后再手动发布。

首次准备（密钥只生成一次，放在仓库目录外，不要提交到仓库）：

```bash
SIGN_DIR="$HOME/esimkeeper-signing"   # 仓库目录外的任意安全路径
mkdir -p "$SIGN_DIR"
keytool -genkeypair -keystore "$SIGN_DIR/esim-release.jks" -alias esimkeeper \
  -keyalg RSA -keysize 2048 -validity 10000
base64 < "$SIGN_DIR/esim-release.jks" > "$SIGN_DIR/esim-release.jks.b64"
```

把 keystore 与口令离线备份（丢失后无法覆盖升级）。在 GitHub 仓库 **Settings → Secrets and variables → Actions** 添加以下 Secrets：

- `ANDROID_KEYSTORE_BASE64`：`esim-release.jks.b64` 的内容
- `ANDROID_KEYSTORE_PASSWORD`：keystore 口令
- `ANDROID_KEY_ALIAS`：密钥别名（示例为 `esimkeeper`）
- `ANDROID_KEY_PASSWORD`：密钥口令

发版步骤：

1. 递增 `android/app/build.gradle.kts` 的 `versionCode`，按需修改 `versionName`（如 `0.1.0`）。
2. 提交后打与 `versionName` 一致的标签并推送：`git tag v0.1.0 && git push origin v0.1.0`。
3. 等待 Release workflow 完成；缺少任一签名 Secret、仓库存在 `google-services.json`、或标签与 `versionName` 不一致都会明确失败（不会回退 debug 或未签名包）。
4. 打开 GitHub Releases 中的**草稿**，确认 APK 与 `.sha256` 文件后手动发布。

本地验证签名构建可使用同样四个环境变量：`ESIM_KEYSTORE_PATH`、`ESIM_KEYSTORE_PASSWORD`、`ESIM_KEY_ALIAS`、`ESIM_KEY_PASSWORD`。四项都未设置时 `assembleRelease` 仍构建未签名包；只设置部分会明确报错。公开发布版与自行编译版签名不同，不能互相覆盖安装，换装前请先导出加密备份。

## Worker 部署说明

Worker 不再使用 wrangler 迁移命令：`bun run deploy` 只执行 `wrangler deploy`，表结构由 `worker/src/migrations.ts` 在运行时自动迁移（独立 `schema_migrations` 表）。`worker/src/migrations.ts` 是 schema 的唯一来源，新增版本时追加迁移条目并补测试。
