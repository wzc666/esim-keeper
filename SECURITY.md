# Security Policy

## 报告安全问题

请通过 GitHub 仓库的 **Private vulnerability reporting / Security Advisories** 私下报告，不要公开提交包含漏洞细节或利用方式的 Issue。

报告时请说明影响范围、复现步骤和可能的修复建议，但**不要附带任何真实 Token、邮箱、Firebase 服务账号、`google-services.json` 或线上数据**。

## 范围

这是一个自托管项目：每位使用者部署自己的 Cloudflare Worker 与 D1，并自行设置 `API_TOKEN` 与可选通道密钥。部署配置（域名、D1、Secrets）由使用者自己负责；代码层面的认证绕过、注入、信息泄露、加密备份实现缺陷等属于本项目范围。

## 设计约束

- 所有业务接口使用 Bearer Token 认证，Token 至少 32 个字符，缺失或过短时 fail closed。
- 状态页 `/` 与 `/health` 只返回布尔状态，不输出密钥、邮箱、卡片数据或错误原文，并受限流保护。
- 提醒与通知内容只包含卡名与到期天数，不包含号码与 ICCID。
