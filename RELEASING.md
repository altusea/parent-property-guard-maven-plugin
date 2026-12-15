# 发布到 Maven Central

本文档针对本仓库（`io.github.altusea:parent-property-guard-maven-plugin`）的本地发布流程。
发布通过 Sonatype Central Portal 完成，使用 `maven-release-plugin` 打 tag，再由 `release` profile
完成 sources/javadoc、GPG 签名和上传。

## 一次性准备

### 1. 验证 namespace

1. 登录 [Central Portal](https://central.sonatype.com/)（用 GitHub 账号 `altusea`）。
2. 在 Namespaces 中添加并验证 `io.github.altusea`。
   `io.github.*` 通过 GitHub 账号验证，不需要 DNS。
3. 确认状态为已验证，否则上传会被拒绝。

参考：[Namespace verification](https://central.sonatype.org/register/namespace/)。

### 2. 生成并发布 GPG 密钥

```bash
# 交互式生成，建议 RSA 4096，设置 passphrase
gpg --full-generate-key

# 查看密钥
gpg --list-secret-keys --keyid-format LONG

# 发布公钥（把 <KEY_ID> 换成上一步显示的 key id）
gpg --keyserver keyserver.ubuntu.com --send-keys <KEY_ID>
gpg --keyserver keys.openpgp.org --send-keys <KEY_ID>
```

`keys.openpgp.org` 可能会要求通过邮件验证公钥。签名密钥只需要一个，签名时可能需要输入
passphrase；Maven GPG 插件会调用 gpg-agent。

### 3. 获取 Central Portal User Token

在 Central Portal 的 Account 页面生成 **User Token**（不是登录密码，也不是旧的 OSSRH Token），
写入 `~/.m2/settings.xml` 的 `<servers>` 中，`id` 必须是 `central`：

```xml
<settings>
  <!-- 现有的 <mirrors> 可以保留，mirror 只影响依赖下载，不影响上传 -->
  <servers>
    <server>
      <id>central</id>
      <username>你的 Token Username</username>
      <password>你的 Token Password</password>
    </server>
  </servers>
</settings>
```

参考：[Generating a Portal Token](https://central.sonatype.org/publish/generate-portal-token/)。

### 4. 确认 Git 权限

`release:prepare` 会提交版本变更、创建 tag 并推送到
`https://github.com/altusea/parent-property-guard-maven-plugin.git`，需要本机有 push 权限。
`scm.developerConnection` 使用的是 HTTPS，本机 git credential 需要有权限。

## 发布步骤

当前 POM 版本应为 `1.0.0-SNAPSHOT`（`release:prepare` 要求开发版本是 SNAPSHOT）。

```bash
# 1. 检查构建和测试
mvn clean verify

# 2. 可选：预先验证 release profile 能生成 sources/javadoc（跳过 GPG 签名）
mvn -Prelease -Dgpg.skip=true verify

# 3. 准备发布：会询问 release version、tag、下一版开发版本
mvn release:prepare

# 4. 检出 tag、执行 deploy（会激活 release profile，进行签名并上传）
mvn release:perform
```

建议在提示时填写：

- release version：`1.0.0`
- tag：`v1.0.0`
- next development version：`1.0.1-SNAPSHOT`（或 `1.1.0-SNAPSHOT`）

`release:prepare` 成功后会自动推送 release commit、tag 和下一版 SNAPSHOT commit。
`release:perform` 期间可能会要求输入 GPG passphrase。

## 在 Central Portal 确认发布

当前 `central-publishing-maven-plugin` 配置为 `<autoPublish>false</autoPublish>`：

1. 打开 Central Portal → Deployments，找到刚上传的 deployment。
2. 等待状态变为 validated（通常几分钟）。
3. 点击 **Publish** 完成发布。

如果希望以后自动发布，可以把 `pom.xml` 中的 `autoPublish` 改为 `true`（并可选地配置
`<waitUntil>published</waitUntil>`）。

发布后可在
[Central Portal 构件页](https://central.sonatype.com/artifact/io.github.altusea/parent-property-guard-maven-plugin)
查看，消费者直接使用：

```xml
<groupId>io.github.altusea</groupId>
<artifactId>parent-property-guard-maven-plugin</artifactId>
<version>1.0.0</version>
```

## 常见问题

- **401/403**：确认使用的是 Portal 生成的 User Token、`settings.xml` 中的 server id 是 `central`、
  namespace 已完成验证。
- **GPG 签名失败**：确认 `gpg --list-secret-keys` 能看到密钥，并能用对应私钥签名；注意公钥已发布。
- **release:prepare 报不是 SNAPSHOT**：检查 `pom.xml` 的 version 是否以 `-SNAPSHOT` 结尾。
- **工作区不干净**：先提交或清理未跟踪文件。
- **已经发布过的版本不能重新上传**：Central 的发布不可变，失败后请升版本再发布。
