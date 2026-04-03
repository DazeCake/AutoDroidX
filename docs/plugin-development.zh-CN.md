# AutoDroidX JVM 插件开发指南

## 介绍

本文档面向 AutoDroidX 的外部插件开发者，说明如何基于当前插件系统开发、打包、分发并调试 JVM 插件。

AutoDroidX 当前插件系统的核心定位如下：

- 插件由 `agent` 直接加载和执行
- `server` 只负责将插件部署到设备、拉起 `agent` 并转发调用
- 插件主类必须实现 `JvmPlugin`
- 所有 JVM 插件都必须以单例形式暴露主类
- 插件只支持在插件管理器服务启动前加载，在停止时卸载
- 当前不支持热加载和热卸载

如果你开发的是打包为 JAR 的 JVM 插件，尤其需要注意：

- 主类必须实现 `JvmPlugin`
- Kotlin 插件主类应实现为 `object`
- Java 插件主类应提供静态单例入口
- 仅有普通类但未实现 `JvmPlugin` 的 JAR 不会被 `JvmPluginLoader` 识别和加载

## 插件模型总览

当前插件系统的核心接口位于 `agent` 模块的 `com.dazecake.autodroidx.plugin` 包下。

### 类型关系

- `JvmPlugin`：所有 JVM 插件的基础接口
- `KotlinPlugin`：Kotlin 平台插件标记接口
- `JavaPlugin`：Java 平台插件标记接口
- `AbstractJvmPlugin`：由 `PluginManager` 生态配套使用的基础抽象类，封装了上下文和生命周期分发

典型开发时推荐直接继承 `AbstractJvmPlugin`，再实现 `KotlinPlugin` 或 `JavaPlugin`。

### 插件主类必须是单例

插件加载器不会为你的插件主类随意调用公开构造器，而是要求主类暴露单例实例。

当前加载器支持两种单例约定：

- Kotlin `object`
- Java 静态 `getInstance()` 方法，或静态 `INSTANCE` 字段

如果主类不满足这两个约定之一，插件会被跳过。

### 插件扩展面

当前已提供的主要扩展面如下：

- `ApiRegistryExtensionPlugin`
- `ApiRegistryOverridePlugin`

其中：

- `ApiRegistryExtensionPlugin` 用于向 `ApiRegistry` 注册扩展能力
- `ApiRegistryOverridePlugin` 用于包装并重载现有 API 实现

建议优先原则：

- 如果能力属于通用能力，优先上浮到 `api` 包
- 如果插件只是组合现有公共能力完成某个业务流程，可以只在插件内编排
- 不要绕过公共 API 直接依赖 `agent` 的内部实现

## 生命周期

每个 JVM 插件至少具有以下四个生命周期：

1. `onInit`
2. `onLoad`
3. `onEnable`
4. `onDisable`

当前 `PluginManager` 会按依赖顺序依次执行：

1. 初始化所有插件
2. 加载所有插件
3. 启用所有插件
4. 在停止时按逆序禁用插件

### 生命周期职责建议

`onInit`

- 只做轻量初始化
- 校验运行前提
- 准备内存态对象

`onLoad`

- 读取配置
- 建立与插件自身逻辑相关的状态
- 注册 API、API extension 或 API override
- 不建议在这里执行重型业务逻辑

`onEnable`

- 输出启动日志
- 进入可服务状态
- 读取并调用正式 API

`onDisable`

- 清理资源
- 停止后台任务
- 释放持有状态

### 生命周期约束

- 插件只能在插件管理器服务启动前加载
- 插件管理器停止时统一调用 `onDisable`
- 当前不支持在运行中动态安装、卸载、重载插件
- 生命周期中抛出的异常会导致插件进入失败状态
- API 结构的注册窗口应收敛在 `onLoad` 阶段
- 从 `onEnable` 开始，插件应只读并调用 API，而不再修改 API 结构

## 插件描述信息

每个插件都必须提供一份 `PluginDescription`。它描述插件的身份、版本和依赖关系。

### 字段说明

`id`

- 唯一识别标识符
- 仅允许包含英文字母、数字、`.`、`-`
- 不能为空

`version`

- 插件版本号
- 不能为空

`name`

- 面向用户显示的名称
- 可为空

`author`

- 作者信息
- 可为空

`dependencies`

- 依赖的其他插件 ID 与可选版本范围
- 可为空

`info`

- 面向用户显示的描述信息
- 可为空

### 描述信息的两种来源

插件描述可以通过两种方式提供：

1. 在插件主类构造器中直接声明
2. 通过资源文件覆盖

资源文件路径格式如下：

```text
META-INF/autodroidx/plugins/<插件主类全限定名>.properties
```

示例：

```properties
id=adx.benchmark.external.jar
version=1.0.0
name=External Benchmark Plugin
author=AutoDroidX
info=Standalone side-loaded benchmark plugin packaged as a JAR.
```

如果资源文件中的 `id` 与主类中的 `description.id` 不一致，加载会失败。

### 依赖声明格式

依赖字段当前通过分号分隔多个依赖，单个依赖格式为：

```text
plugin.id@versionRange
```

例如：

```text
adx.core.tools@>=1.0.0;adx.vision.ext@>=1.2.0
```

如果不需要版本范围，可以只写插件 ID。

## 开发一个 Kotlin 插件

### 最小插件示例

```kotlin
package com.example.adx.plugin

import com.dazecake.autodroidx.plugin.AbstractJvmPlugin
import com.dazecake.autodroidx.plugin.KotlinPlugin
import com.dazecake.autodroidx.plugin.PluginDescription
import com.dazecake.autodroidx.plugin.PluginType

object HelloPlugin : AbstractJvmPlugin(
    pluginType = PluginType.API_EXTENSION,
    description = PluginDescription(
        id = "com.example.hello",
        version = "1.0.0",
        name = "Hello Plugin",
        author = "Example",
        info = "A minimal AutoDroidX plugin.",
    ),
), KotlinPlugin {
    override fun onPluginInit() {
        logger.info("plugin init")
    }

    override fun onPluginEnable() {
        logger.info("plugin enable, package=${context.runtimeMetadata?.applicationId.orEmpty()}")
    }
}
```

### 为什么推荐继承 `AbstractJvmPlugin`

继承 `AbstractJvmPlugin` 后，你可以直接获得：

- `context`
- `logger`
- 四个生命周期的模板方法

你只需要重写：

- `onPluginInit`
- `onPluginLoad`
- `onPluginEnable`
- `onPluginDisable`

而不必自己处理上下文注入。

## 开发一个 Java 插件

Java 插件与 Kotlin 插件遵循相同生命周期，但主类必须显式暴露静态单例。

### 最小 Java 插件示例

```java
package com.example.adx.plugin;

import com.dazecake.autodroidx.plugin.AbstractJvmPlugin;
import com.dazecake.autodroidx.plugin.JavaPlugin;
import com.dazecake.autodroidx.plugin.PluginDescription;
import com.dazecake.autodroidx.plugin.PluginType;

public final class HelloJavaPlugin extends AbstractJvmPlugin implements JavaPlugin {
    private static final HelloJavaPlugin INSTANCE = new HelloJavaPlugin();

    private HelloJavaPlugin() {
        super(
            PluginType.API_EXTENSION,
            new PluginDescription(
                "com.example.hello.java",
                "1.0.0",
                "Hello Java Plugin",
                "Example",
                java.util.Collections.emptyList(),
                "A minimal Java plugin."
            )
        );
    }

    public static HelloJavaPlugin getInstance() {
        return INSTANCE;
    }

    @Override
    protected void onPluginEnable() {
        logger.info("plugin enable");
    }
}
```

建议：

- 使用私有构造器
- 使用静态单例字段
- 暴露 `getInstance()`

## 扩展公共 API

如果你的插件要新增通用能力，应优先扩展现有 API，而不是另起一套 facade。

当前可扩展的公共 API 为：

- `OperationApi`
- `VisionApi`
- `SystemApi`

推荐的扩展方式为：

- `ApiRegistryExtensionPlugin`
- `ApiRegistryOverridePlugin`

插件在 `onLoad` 阶段通过 `JvmPluginContext.registry` 或上述接口向
`ApiRegistry` 注册能力。

新式模型下，插件可以做三件事：

- 获取现有正式 API
- 注册新的 API
- 注册 API extension / API override

适用场景：

- 新增一种点击或输入实现
- 新增一种图像识别或观测实现
- 新增一种系统级能力
- 包装并重载现有 API 的实现策略

不适用场景：

- 只是将多个现有 API 编排为一个业务流程

如果只是业务编排，通常不需要扩展公共 API。

### 通过 `JvmPluginContext.registry` 直接获取 API

插件上下文当前已注入 `registry`，因此插件可直接获取正式 API：

```kotlin
override fun onPluginEnable() {
    val visionApi = context.registry.getApi<VisionApi>()
    val systemApi = context.registry.getApi<SystemApi>()
    logger.info("foreground=${systemApi.foregroundApp().packageName}")
}
```

### 注册 API extension

```kotlin
object DemoExtensionPlugin : AbstractJvmPlugin(
    pluginType = PluginType.API_EXTENSION,
    description = PluginDescription(
        id = "com.example.extension",
        version = "1.0.0",
    ),
), KotlinPlugin, ApiRegistryExtensionPlugin {
    override fun createApiExtensions(): List<ApiExtension> =
        listOf(MyVisionExtension())
}
```

### 注册 API override

```kotlin
object DemoOverridePlugin : AbstractJvmPlugin(
    pluginType = PluginType.API_EXTENSION,
    description = PluginDescription(
        id = "com.example.override",
        version = "1.0.0",
    ),
), KotlinPlugin, ApiRegistryOverridePlugin {
    override fun createApiOverrides(): List<ApiOverride<*>> =
        listOf(RoiWaitPixelOverride())
}
```

## `ADXLogger` 与运行上下文

插件可以通过 `JvmPluginContext` 和 `ADXLogger` 获取运行时上下文与统一日志能力。

### `JvmPluginContext`

当前上下文中包含：

- `description`
- `runtimeMetadata`
- `logger`
- `registry`

### `ADXLogger`

插件推荐统一使用 `ADXLogger` 输出日志，而不是自行拼接系统日志标签。

示例：

```kotlin
override fun onPluginLoad() {
    logger.info("runtimeApplicationId=${context.runtimeMetadata?.applicationId.orEmpty()}")
}
```

日志会自动附带插件前缀，便于调试和排障。

## 资源文件与插件发现机制

AutoDroidX 当前使用“类似 `ServiceLoader`，但更灵活”的资源发现机制。

### 插件入口清单

每个插件包都应包含：

```text
META-INF/autodroidx/plugins.list
```

内容为插件主类全限定名列表，每行一个，例如：

```text
com.example.adx.plugin.HelloPlugin
com.example.adx.plugin.ExtraPlugin
```

### 描述信息覆盖文件

如果需要通过资源文件补充或覆盖描述信息，还应提供：

```text
META-INF/autodroidx/plugins/<主类全限定名>.properties
```

### 当前加载来源

当前插件加载器会同时扫描：

1. `agent` 自身 classpath 中的插件
2. 设备目录 `/data/local/tmp/autodroidx/plugins` 下的外部 `jar` 或 `apk`

对外部 JAR 或 APK，会使用 `DexClassLoader` 进行加载。

## 推荐目录结构

一个独立插件工程可采用如下结构：

```text
benchmark-plugin/
  build.gradle.kts
  settings.gradle.kts
  src/main/kotlin/com/example/adx/plugin/HelloPlugin.kt
  src/main/resources/META-INF/autodroidx/plugins.list
  src/main/resources/META-INF/autodroidx/plugins/com.example.adx.plugin.HelloPlugin.properties
```

## Gradle 构建建议

### 最小 Kotlin JVM 工程

```kotlin
plugins {
    kotlin("jvm") version "2.3.20"
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    compileOnly(kotlin("stdlib"))
    compileOnly(files("../../agent/build/tmp/kotlin-classes/debug"))
}
```

建议：

- 对 `agent` 相关依赖使用 `compileOnly`
- 避免将 `agent` 打包进插件产物
- 与 `agent` 目标字节码版本保持兼容

## 打包为设备可加载的 JAR

普通 JVM JAR 不能直接保证在 Android 侧被 `DexClassLoader` 正常加载。对于设备侧载插件，推荐将插件产物转换为包含 `classes.dex` 的 dex JAR。

一个可参考的流程是：

1. 先生成普通 JAR
2. 提取资源文件
3. 使用 Android SDK 的 `d8` 将 class 转为 dex
4. 将资源和 dex 一起重新打包为最终 JAR

如果你采用独立插件工程，推荐像下面这样提供一个 `dexJar` 任务。

打包后的产物通常类似：

```text
build/libs/your-plugin-1.0.0-dex.jar
```

## 分发与安装

当前设备侧外部插件目录约定为：

```text
/data/local/tmp/autodroidx/plugins
```

你可以通过 `adb push` 将插件推送到设备：

```bash
adb -s <serial> push build/libs/your-plugin-1.0.0-dex.jar /data/local/tmp/autodroidx/plugins/
```

插件必须在 `agent` 插件管理器服务启动前就位，才能在本轮启动中被发现。

当前职责分工如下：

- `plugin`：由 `agent` 直接加载、持有和执行
- `server`：负责部署插件、启动 `agent`、转发请求

不要将 `server` 视为插件内部 API 的承载层。

## 验证插件是否已加载

可以从以下几个角度验证：

### 1. 查看插件列表

通过 `plugin_list` 对应能力确认插件是否已被识别和启用。

### 2. 查看生命周期日志

在 `onInit`、`onLoad`、`onEnable`、`onDisable` 中输出日志，确认生命周期顺序是否符合预期。

### 3. 调用插件能力

如果插件提供了：

- API handler
- session 命令

应在部署后做一次真实调用验证，而不是只检查加载状态。

## 发布前检查清单

- 主类实现了 `JvmPlugin`
- Kotlin 主类使用 `object`，或 Java 主类提供静态单例入口
- `PluginDescription` 完整且 `id` 合法
- `META-INF/autodroidx/plugins.list` 已包含主类全限定名
- 如果使用描述资源文件，内容与主类描述不冲突
- 未直接依赖 `agent` 内部未公开实现
- 通用能力优先通过 `api` 包暴露
- 设备侧产物已转换为 dex JAR
- 已在真实设备上完成加载与调用验证

## 常见错误与排查

### 插件主类未实现 `JvmPlugin`

现象：

- 插件被扫描到但被跳过

原因：

- `JvmPluginLoader` 会先检查目标类是否实现 `JvmPlugin`

### 主类不是单例

现象：

- 插件实例化失败

原因：

- 主类既没有 Kotlin `object` 的 `INSTANCE`
- 也没有 Java 静态 `INSTANCE` 或 `getInstance()`

### 缺少 `plugins.list`

现象：

- JAR 已推送，但完全未被发现

原因：

- 加载器依赖 `META-INF/autodroidx/plugins.list` 枚举主类

### 描述资源文件与主类描述冲突

现象：

- 插件加载失败

原因：

- `.properties` 中的 `id` 与主类中的 `description.id` 不一致

### 依赖插件缺失或版本不满足

现象：

- 插件启动失败

原因：

- `PluginManager` 在计算加载顺序时会校验依赖存在性和版本范围

### 打出来的是普通 JAR

现象：

- 桌面 JVM 可用，设备侧加载异常

原因：

- Android 设备侧载通常需要包含 dex 的 JAR，而不是仅含 `.class` 的普通 JAR

## 最佳实践

- 插件主类只负责生命周期和扩展点注册
- 业务逻辑放在独立类中，避免主类过重
- 优先通过 `OperationApi`、`VisionApi`、`SystemApi` 访问能力
- 不要长期依赖专用临时命令来承载通用能力
- 使用 `ADXLogger` 统一日志格式
- 在 `onInit` 和 `onLoad` 中保持轻量
- 明确维护插件 ID、版本和依赖关系
- 每次发布前都做真实设备验证

## 完整打包与侧载流程示例

下面给出一个典型流程：

1. 编写插件主类和业务逻辑
2. 编写 `META-INF/autodroidx/plugins.list`
3. 可选编写插件描述 `.properties`
4. 执行 Gradle 打包任务生成 dex JAR
5. 使用 `adb push` 将产物推送到 `/data/local/tmp/autodroidx/plugins`
6. 启动或重启 `agent`
7. 通过 `plugin_list` 和真实命令调用验证插件是否工作

## 当前实现限制

本文档基于当前代码实现，以下能力暂未提供：

- 热加载
- 热卸载
- 独立插件数据目录规范
- 插件中心或自动更新机制
- 完整隔离的插件依赖解析系统

如果未来插件系统发生演进，应同步更新本文档，而不是让文档描述超前于实现。
