# Parent Property Guard Maven Plugin

一个 Maven 插件：检查当前 POM 中显式声明的 `properties`，是否**覆写了父 POM（含祖先 POM）中同名的属性，并且把版本号改小了**。发现这种“降级”时默认让构建失败。

例如父 POM 定义：

```xml
<properties>
  <junit.version>5.10.2</junit.version>
</properties>
```

子 POM 写：

```xml
<properties>
  <junit.version>5.9.0</junit.version>
</properties>
```

插件会报错并终止构建：

```
[ERROR] [module com.example:sample-child:1.0.0] Property 'junit.version': current value 5.9.0 is lower than parent value 5.10.2 from parent com.example:sample-parent:1.0.0.
[ERROR] Failed to execute goal io.github.altusea:parent-property-guard-maven-plugin:1.0.0-SNAPSHOT:check
        on project sample-child-bad: Found 1 property override(s) below the parent POM's version: junit.version (current=5.9.0, parent=5.10.2)
```

日志中的 `[module groupId:artifactId:version]` 是当前正在检查的模块；多模块构建时可以据此定位是哪一模块触发了规则。

升级（`5.11.0`）、保持一致（`5.10.2`）、新增父 POM 没有的属性、覆盖非版本号属性（如编码、路径）都不会报错。

## 构建与本地安装

需要 JDK 17+ 和 Maven 3.9.x。

```bash
cd parent-property-guard-maven-plugin
mvn clean install
```

## 使用

### 方式一：绑定到 `validate` 阶段（推荐）

在子 POM 中配置：

```xml
<build>
  <plugins>
    <plugin>
      <groupId>io.github.altusea</groupId>
      <artifactId>parent-property-guard-maven-plugin</artifactId>
      <version>1.0.0-SNAPSHOT</version>
      <executions>
        <execution>
          <goals>
            <goal>check</goal>
          </goals>
        </execution>
      </executions>
    </plugin>
  </plugins>
</build>
```

`check` 默认绑定 `validate` 阶段，之后执行 `mvn validate`、`mvn package`、`mvn verify` 等都会自动检查。

如果项目是多模块结构，也可以放在父 POM 的 `<pluginManagement>` 里统一管理版本，再由需要检查的模块声明。

### 方式二：命令行直接调用

```bash
mvn io.github.altusea:parent-property-guard-maven-plugin:1.0.0-SNAPSHOT:check
```

## 参数

| 参数 | 用户属性 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `skip` | `parentPropertyGuard.skip` | `false` | 跳过检查 |
| `failOnViolation` | `parentPropertyGuard.failOnViolation` | `true` | 违规时是否使构建失败；设为 `false` 时只输出 WARN |
| `excludedProperties` | `parentPropertyGuard.excludedProperties` | 空 | 永不检查的属性名列表；命令行可用逗号分隔，如 `-DparentPropertyGuard.excludedProperties=api.version,foo.version` |
| `jsonReportFile` | `parentPropertyGuard.jsonReportFile` | 未设置（不生成） | 仅 `check`：单模块 JSON 报告输出路径；相对路径按当前模块的 basedir 解析，父目录会自动创建 |
| `aggregateReportFile` | `parentPropertyGuard.aggregateReportFile` | 未设置（不生成） | 仅 `check-aggregate`：所有模块汇总的 JSON 报告输出路径；相对路径按聚合根项目的 basedir 解析，父目录会自动创建 |

POM 中配置示例：

```xml
<configuration>
  <failOnViolation>false</failOnViolation>
  <jsonReportFile>${project.build.directory}/parent-property-guard-report.json</jsonReportFile>
  <excludedProperties>
    <excludedProperty>api.level</excludedProperty>
  </excludedProperties>
</configuration>
```

命令行临时关闭（只告警）：

```bash
mvn validate -DparentPropertyGuard.failOnViolation=false
```

## 流水线集成（JSON 报告）

插件支持两种 JSON 报告：

- `check`（逐模块）：每个模块写自己的报告，使用 `jsonReportFile`，报告 schema 为 `1`。
- `check-aggregate`（聚合）：在聚合根执行一次，检查当前 reactor 的所有项目，只写一份报告，使用 `aggregateReportFile`，报告 schema 为 `2`。

两种报告都在构建失败抛出异常之前写入，因此失败时也能读取；跳过检查、无父 POM 等情况同样会写报告。不设置对应路径时不会生成文件，原有日志和退出码行为不变。

### 单模块 / 逐模块报告（`check`）

推荐在 POM 中用 `${project.build.directory}` 指定每个模块各自的路径，避免多模块互相覆盖：

```xml
<configuration>
  <jsonReportFile>${project.build.directory}/parent-property-guard-report.json</jsonReportFile>
</configuration>
```

命令行方式：

```bash
mvn -pl module-a validate \
  -DparentPropertyGuard.jsonReportFile=target/parent-property-guard-report.json
```

单模块报告示例（`status=violation`）：

```json
{
  "schemaVersion": 1,
  "status": "violation",
  "buildFailed": true,
  "module": {
    "groupId": "com.example.parentguard.samples",
    "artifactId": "sample-child-bad",
    "version": "1.0.0"
  },
  "parent": {
    "groupId": "com.example.parentguard.samples",
    "artifactId": "sample-parent",
    "version": "1.0.0"
  },
  "declaredProperties": 7,
  "violations": [
    {
      "property": "junit.version",
      "currentValue": "5.9.0",
      "parentValue": "5.10.2"
    }
  ]
}
```

字段说明：

| 字段 | 说明 |
| --- | --- |
| `schemaVersion` | 报告结构版本：单模块为 `1`，聚合报告为 `2` |
| `status` | `passed`（检查通过）、`violation`（发现降级）、`skipped`（跳过/模型不可用）、`not-applicable`（无父 POM） |
| `buildFailed` | 该模块/本次构建是否以失败结束；`violation` 且 `failOnViolation=true` 时为 `true`，`failOnViolation=false` 时为 `false` |
| `module` | 当前检查模块的 Maven 坐标 |
| `parent` | 直接父 POM 的 Maven 坐标，无父 POM 时为 `null` |
| `declaredProperties` | 当前 POM 声明的属性数量；跳过或无父 POM 时为 `0` |
| `violations` | 违规属性列表，每项包含 `property`、`currentValue`、`parentValue` |

### 多模块聚合报告（`check-aggregate`）

把聚合 goal 绑定在聚合根 POM 上一次，并用 `<inherited>false</inherited>` 阻止子模块重复执行：

```xml
<build>
  <plugins>
    <plugin>
      <groupId>io.github.altusea</groupId>
      <artifactId>parent-property-guard-maven-plugin</artifactId>
      <version>1.0.0-SNAPSHOT</version>
      <inherited>false</inherited>
      <executions>
        <execution>
          <id>aggregate-check</id>
          <goals>
            <goal>check-aggregate</goal>
          </goals>
          <configuration>
            <aggregateReportFile>${project.build.directory}/parent-property-guard-report.json</aggregateReportFile>
          </configuration>
        </execution>
      </executions>
    </plugin>
  </plugins>
</build>
```

从聚合根目录执行完整 reactor：

```bash
mvn -B validate
```

也可以在命令行直接调用聚合 goal（不需要先在 POM 中绑定）：

```bash
mvn -B io.github.altusea:parent-property-guard-maven-plugin:1.0.0-SNAPSHOT:check-aggregate \
  -DparentPropertyGuard.aggregateReportFile=target/parent-property-guard-report.json
```

说明：

- `check-aggregate` 会自己检查当前 reactor 中的所有项目，不需要再逐个绑定 `check`。如果两种 goal 同时绑定，会重复检查并生成两套日志和报告；聚合场景建议只绑定聚合 goal。
- 聚合使用一份共享配置：`skip`、`failOnViolation`、`excludedProperties` 作用于所有模块。单个模块也可以在自身的 `<properties>` 中设置 `parentPropertyGuard.skip=true` 来跳过该模块。
- 报告包含 `${reactorProjects}` 中的所有项目，也包括聚合根工程自身（根工程没有父 POM 时其状态为 `not-applicable`）。
- 聚合报告路径按执行聚合 goal 的根项目 basedir 解析。聚合 goal 需要在聚合根上运行；从子模块单独构建或 `-pl` 未包含聚合根工程时，不会生成聚合报告。

聚合报告示例（`schemaVersion=2`）：

```json
{
  "schemaVersion": 2,
  "status": "violation",
  "buildFailed": true,
  "moduleCount": 3,
  "modules": [
    {
      "status": "not-applicable",
      "buildFailed": false,
      "module": {
        "groupId": "com.example.agg",
        "artifactId": "root",
        "version": "1.0.0"
      },
      "parent": null,
      "declaredProperties": 0,
      "violations": []
    },
    {
      "status": "violation",
      "buildFailed": true,
      "module": {
        "groupId": "com.example.agg",
        "artifactId": "module-a",
        "version": "1.0.0"
      },
      "parent": {
        "groupId": "com.example.agg",
        "artifactId": "root",
        "version": "1.0.0"
      },
      "declaredProperties": 1,
      "violations": [
        {
          "property": "junit.version",
          "currentValue": "5.9.0",
          "parentValue": "5.10.2"
        }
      ]
    }
  ]
}
```

聚合报告的顶层字段：

| 字段 | 说明 |
| --- | --- |
| `schemaVersion` | 固定为 `2` |
| `status` | 任一模块有违规时为 `violation`；否则至少一个模块为 `passed` 时为 `passed`；否则至少一个为 `skipped` 时为 `skipped`；否则为 `not-applicable` |
| `buildFailed` | 任一模块的 `buildFailed` 为 `true` 时为 `true`；受 `failOnViolation` 影响 |
| `moduleCount` | `modules` 数组长度 |
| `modules` | 每个模块对应一个条目，字段与单模块报告相同（`status`、`buildFailed`、`module`、`parent`、`declaredProperties`、`violations`），不含 `schemaVersion` |

如果希望流水线自己根据报告决定是否失败，可以配合 `failOnViolation=false`：

```bash
# 逐模块报告
mvn -B validate \
  -DparentPropertyGuard.failOnViolation=false \
  -DparentPropertyGuard.jsonReportFile=target/parent-property-guard-report.json
jq -e '.violations | length == 0' target/parent-property-guard-report.json

# 聚合报告
mvn -B validate \
  -DparentPropertyGuard.failOnViolation=false \
  -DparentPropertyGuard.aggregateReportFile=target/parent-property-guard-report.json
jq -e '([.modules[].violations[]] | length) == 0' target/parent-property-guard-report.json
```

## 判定规则

1. **只检查当前 POM 自己声明的属性**：通过 Maven 的原始模型（original model）取出当前 POM 的 `<properties>`，继承自父 POM 的属性不算当前 POM 的声明。
2. **父方基准是父 POM 的生效属性**：实现上取直接父项目的 `getProperties()`，它已经包含父 POM 自身及其祖先 POM（parent 的 parent 及更高层）的属性；父 POM 覆盖祖先的值时以父 POM 为准。若父 POM 的生效属性中没有同名属性，则不算覆写，直接忽略。详见下面的“父 POM 本身也有 parent”。
3. **比较的是解析后的值**：当前 POM 的属性若是表达式（如 `${foo.base.version}`），使用当前项目生效属性中的解析结果再比较；父方使用父项目的生效属性值。
4. **只比较“像版本号”的值**：值需匹配 `^\d+(?:[._+-][0-9A-Za-z]+)*$`，例如 `1`、`1.2.3`、`1.0.0-SNAPSHOT`、`2.1.0.RELEASE`、`1.2.3-rc1+build.5`。`UTF-8`、`${revision}`、路径等非版本值会被忽略。
5. **版本大小使用 Maven 自己的 `ComparableVersion` 规则**（`org.apache.maven.artifact.versioning.ComparableVersion`）：`1.9 < 1.10`、`1.0 == 1.0.0`、`1.0.0-SNAPSHOT < 1.0.0`、`1.0.0 == 1.0.0.RELEASE`。只有严格小于父方版本才报错；相等或更高都允许。

## 父 POM 本身也有 parent

已考虑并验证。插件读取的是直接父项目的**生效属性**（`project.getParent().getProperties()`），由 Maven 合并好父 POM 自己及其祖先 POM 的属性，而不是只读直接父 POM 的原始 `<properties>`。因此：

- 祖父 POM 定义 `junit.version=5.10.2`，父 POM 没有覆盖，子 POM 写 `5.9.0`：报错，基准是 `5.10.2`。
- 祖父 POM 定义 `slf4j.version=2.0.13`，父 POM 覆盖为 `2.0.14`，子 POM 写 `2.0.13`：报错，基准是父 POM 的 `2.0.14`。
- 祖父 POM 定义 `junit.version=5.10.2`，子 POM 写 `5.11.0`：通过。
- 祖先链更深（曾祖父等）时同理，基准始终是直接父项目的生效属性。

报错信息里的 `from parent groupId:artifactId:version` 显示的是直接父 POM 的坐标；实际比较值可能来自它的祖先。

## 示例工程

`examples/` 下有可直接运行的三层 POM：

- `examples/grandparent`：祖先 POM，定义 `junit.version=5.10.2` 和 `slf4j.version=2.0.13`
- `examples/parent`：父 POM，本身继承自 `grandparent`；不重写 `junit.version`，把 `slf4j.version` 覆盖为 `2.0.14`
- `examples/child-bad`：把 `junit.version` 降到 `5.9.0`（低于从祖父继承的 `5.10.2`），把 `slf4j.version` 降到 `2.0.13`（低于父 POM 的 `2.0.14`），应当构建失败并同时报告这两个属性
- `examples/child-good`：只做升级/保持一致，应当构建成功

```bash
# 先安装插件到本地仓库
mvn install

# 预期 BUILD FAILURE，并同时指出 junit.version 和 slf4j.version
mvn -f examples/child-bad/pom.xml validate

# 预期 BUILD SUCCESS
mvn -f examples/child-good/pom.xml validate
```

示例默认使用 `1.0.0-SNAPSHOT`，与当前 `pom.xml` 版本一致；在项目根目录执行 `mvn install` 后即可直接运行。要验证其他版本时，修改示例里的 `parentPropertyGuard.plugin.version`，或命令行覆盖，例如 `-DparentPropertyGuard.plugin.version=1.0.0`。

## 常见问题

### `Plugin io.github.altusea:parent-property-guard-maven-plugin:1.0.0 or one of its dependencies could not be resolved`

本地 `mvn install` 安装的是当前 `pom.xml` 的版本（当前为 `1.0.0-SNAPSHOT`），但 POM 或命令行引用的是另一个版本（例如尚未发布的 `1.0.0`）。让两处版本保持一致；或者用属性覆盖：

```bash
mvn -f examples/child-bad/pom.xml validate -DparentPropertyGuard.plugin.version=1.0.0-SNAPSHOT
```

### `No plugin found for prefix 'parent-property-guard'`

短前缀需要插件在 Maven 的 pluginGroups 中。改用完整坐标：

```bash
mvn io.github.altusea:parent-property-guard-maven-plugin:1.0.0-SNAPSHOT:check
```

或在 `~/.m2/settings.xml` 的 `<pluginGroups>` 中加入 `io.github.altusea`。

### `Found N property override(s) below the parent POM's version`

这是检查到子 POM 确实降低了父 POM 的版本，属于预期行为。如果只想先看告警而不让构建失败：

```bash
mvn validate -DparentPropertyGuard.failOnViolation=false
```

## 发布到 Maven Central

项目已经配置好发布所需的 POM 元数据、`release` profile（sources/javadoc、GPG 签名、Central Portal 上传）和 `maven-release-plugin`。首次发布前需要完成 namespace 验证、Portal Token 和 GPG 密钥等一次性准备，步骤见 [RELEASING.md](RELEASING.md)。

准备完成后执行：

```bash
mvn release:prepare
mvn release:perform
```

## 测试

```bash
mvn test
```

单元测试覆盖：检测降级、忽略升级/相等/新增属性/非版本值/排除项、解析表达式后的当前值、`ComparableVersion` 排序语义，以及单模块/聚合 JSON 报告的 schema、空违规、空父 POM、字符串转义和目录创建等。`examples/` 中的三层 POM（grandparent → parent → child）覆盖了父 POM 本身也有 parent 的场景。

## 已知边界

- 若当前 POM 覆盖的属性值解析后仍含未解析表达式（例如父 POM 与当前 POM 对 `${revision}` 的解析结果对不上），该值不像版本号，会被跳过。
- 插件只比较属性值，不检查依赖版本是否与父 POM 的 `dependencyManagement` 一致。
- 属性名相同但父方值不是版本（或当前值不是版本）的情况不报告，插件不会去猜测语义。
- 只检查当前 POM 顶层的 `<properties>`；在 `profile` 中声明的属性不在检查范围内。
