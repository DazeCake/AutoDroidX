# AutoDroidX API Registry 重构设计稿

## 文档状态

本文档是 API 体系重构设计稿，用于确认后续实现方向。

本文档描述的是目标设计，不代表当前代码已经全部实现。

## 设计目标

本次重构要解决以下问题：

- `session` 目前承担了部分插件业务入口职责，边界不够纯
- 插件扩展 API 与插件直接暴露 session 命令是两套模型，语义不统一
- `operation`、`vision`、`system` API 虽然已经是能力中心，但缺少统一的顶层 API 抽象
- 插件虽然运行在 JVM 内部，但还没有通过统一注册中心直接获取、注册、扩展、重载 API
- 后续 `scriptx` 后端引擎需要自动导出 API 能力，当前缺少规范化的命令元数据体系

本次设计的目标是：

- 以 `api` 作为能力定义、能力组织、能力导出的唯一正式中心
- 以 `ApiRegistry` 作为统一 API 注册、查询、扩展、重载中心
- 让插件通过 `JvmPluginContext.registry` 直接触达 agent 核心 API
- 让 `session` 回归为纯协议层，只负责 `server <-> agent` 交互
- 为后续 `scriptx` 自动绑定导出提供稳定命令元数据

## 总体原则

- `session` 只负责协议、会话、请求路由和结果回传
- `runner` 只负责统一 API 调用执行
- `api` 负责正式能力建模、扩展和重载
- `runtime` 只负责底层执行支撑，不直接暴露给插件
- `plugin` 只负责加载、生命周期、依赖管理，并通过 `ApiRegistry` 注入能力

## 总体结构

```text
server
  -> session
    -> runner
      -> ApiRegistry
        -> api
          -> runtime

plugin
  -> PluginManager
    -> JvmPluginContext.registry
      -> ApiRegistry
```

### 关键边界

- 插件不再依赖 `session` 才能参与 agent 能力体系
- 插件通过 `ApiRegistry` 获取、注册、扩展、重载 API
- `session` 不再承载插件私有业务模型
- 所有可复用能力都应先归属某个 API 域

## API 顶层模型

### `Api`

`Api` 是所有正式 API 的顶层接口，用于回答“什么叫一个 API”。

建议定义如下：

```kotlin
interface Api {
    val metadata: ApiMetadata
}
```

### `ApiMetadata`

`ApiMetadata` 只描述 API 级元数据，不直接持有方法命令列表。

建议定义如下：

```kotlin
data class ApiMetadata(
    val id: String,
    val version: String,
    val command: String,
    val name: String? = null,
    val description: String? = null,
)
```

字段语义：

- `id`
  - 内部稳定标识，例如 `vision`
- `version`
  - API 版本号
- `command`
  - 对外导出命令前缀，例如 `vision`
- `name`
  - 供人类阅读的名称
- `description`
  - API 说明文字

### `ApiCommandMetadata`

方法级命令元数据从 `ApiMetadata` 中独立出来，并由 API 在注册时自注册。

建议定义如下：

```kotlin
data class ApiCommandMetadata(
    val apiId: String,
    val methodName: String,
    val command: String,
    val description: String? = null,
)
```

示例：

```text
apiId=vision
methodName=waitPixel
command=vision.wait_pixel
description=等待像素命中
```

## BaseApi 设计

### 设计目的

`BaseApi` 用于提供统一基础实现，避免每个 API 域都各自定义上下文、日志和命令注册逻辑。

### 建议定义

```kotlin
data class ApiContext(
    val registry: ApiRegistry,
    val logger: ADXLogger,
)
```

```kotlin
abstract class BaseApi(
    final override val metadata: ApiMetadata,
) : Api {
    protected lateinit var context: ApiContext
        private set

    internal fun attachContext(context: ApiContext) {
        this.context = context
        onAttached()
    }

    internal fun registerInto(registry: ApiRegistryWriter) {
        registerCommands(registry)
    }

    protected val registry: ApiRegistry
        get() = context.registry

    protected val logger: ADXLogger
        get() = context.logger

    protected open fun onAttached() = Unit

    protected open fun registerCommands(registry: ApiRegistryWriter) = Unit

    protected fun command(
        registry: ApiRegistryWriter,
        methodName: String,
        description: String? = null,
    ) {
        registry.registerCommand(
            ApiCommandMetadata(
                apiId = metadata.id,
                methodName = methodName,
                command = "${metadata.command}.${methodName.camelToSnake()}",
                description = description,
            )
        )
    }
}
```

### 设计说明

- `BaseApi` 统一管理 API 上下文和日志
- `BaseApi` 提供 `registerCommands(...)` 钩子
- API 方法命令通过 `command(...)` 自注册
- `command(...)` 自动拼接 `${metadata.command}.xxx`
- 方法级命令不再手写维护在 `ApiMetadata.commands` 列表里

这样可以显著减少重复书写，同时避免方法实现与命令元数据漂移。

## API 域模型

建议保留现有 API 域划分，但统一继承顶层模型。

### `OperationApi`

```kotlin
interface OperationApi : Api

abstract class AbstractOperationApi(
    metadata: ApiMetadata,
) : BaseApi(metadata), OperationApi
```

### `VisionApi`

```kotlin
interface VisionApi : Api {
    fun samplePixel(request: SamplePixelRequest): PixelSampleResponse
    fun waitPixel(request: WaitPixelRequest): WaitPixelResponse
}

abstract class AbstractVisionApi(
    metadata: ApiMetadata,
) : BaseApi(metadata), VisionApi
```

### `SystemApi`

```kotlin
interface SystemApi : Api

abstract class AbstractSystemApi(
    metadata: ApiMetadata,
) : BaseApi(metadata), SystemApi
```

## ApiRegistry 设计

### 设计目的

`ApiRegistry` 是本次重构的核心。

它既要承担：

- API 注册中心
- API 查询中心
- 扩展注册中心
- override 注册中心
- 命令元数据导出中心

又要保证：

- 生命周期内注册窗口受控
- 运行态 API 集合稳定
- 插件只能通过正式 API 触达 agent 能力

### 只读接口

建议只读接口如下：

```kotlin
interface ApiRegistry {
    fun <T : Api> getApi(apiClass: Class<T>): T
    fun getApi(apiId: String): Api?
    fun snapshotMetadata(): List<ApiMetadata>
    fun exportCommands(): List<ApiCommandMetadata>
    fun findCommand(command: String): ApiCommandMetadata?
}
```

### 可写接口

建议写接口如下：

```kotlin
interface MutableApiRegistry : ApiRegistry {
    fun registerApi(api: Api)
    fun registerExtension(extension: ApiExtension)
    fun registerOverride(override: ApiOverride<*>)
    fun registerCommand(command: ApiCommandMetadata)
}
```

### `ApiRegistryWriter`

为了避免 `BaseApi.registerCommands(...)` 能做过多事情，建议单独拆出命令写接口：

```kotlin
interface ApiRegistryWriter {
    fun registerCommand(command: ApiCommandMetadata)
}
```

`BaseApi.registerInto(...)` 只依赖 `ApiRegistryWriter`。

## DefaultApiRegistry 内部结构

建议 `DefaultApiRegistry` 内部至少维护以下结构：

```text
apiById: Map<String, Api>
apiByType: Map<KClass<out Api>, Api>
commandByName: Map<String, ApiCommandMetadata>
extensionsByApiId: Map<String, List<ApiExtension>>
overridesByApiId: Map<String, List<ApiOverride<*>>>
state: registry lifecycle state
```

### 工作流程

1. 注册基础 API
2. 为 API 注入上下文
3. 由 API 自注册命令元数据
4. 收集 extension
5. 收集 override
6. 构建最终 API 实例
7. 冻结 registry
8. 运行期只允许读取和调用

## 插件如何通过 `JvmPluginContext.registry` 直接注册/获取 API

### `JvmPluginContext` 设计

建议将 `registry` 作为正式字段注入插件上下文：

```kotlin
data class JvmPluginContext(
    val description: PluginDescription,
    val runtimeMetadata: RuntimeMetadata? = null,
    val logger: ADXLogger,
    val registry: MutableApiRegistry,
)
```

说明：

- 在插件注册阶段，使用 `MutableApiRegistry`
- 在 API 使用阶段，也可以继续通过同一对象获取 API
- 是否在运行态屏蔽写能力，由 `DefaultApiRegistry` 内部状态控制

### 插件获取 API

插件在生命周期中可以直接获取正式 API：

```kotlin
override fun onPluginEnable() {
    val visionApi = context.registry.getApi(VisionApi::class.java)
    val systemApi = context.registry.getApi(SystemApi::class.java)
}
```

Kotlin 侧可提供便捷扩展：

```kotlin
inline fun <reified T : Api> ApiRegistry.getApi(): T =
    getApi(T::class.java)
```

### 插件注册全新 API

当插件定义新的 API 域时，可以直接注册：

```kotlin
override fun onPluginLoad() {
    context.registry.registerApi(MyDomainApiImpl())
}
```

适用场景：

- 新增 `ocr` API
- 新增 `game` API
- 新增 `gesture_macro` API

### 插件扩展现有 API

当插件只是扩展现有 API 域时，注册 extension：

```kotlin
override fun onPluginLoad() {
    context.registry.registerExtension(MyVisionExtension())
}
```

### 插件重载现有 API

当插件要包装、拦截或替换已有 API 的具体行为时，注册 override：

```kotlin
override fun onPluginLoad() {
    context.registry.registerOverride(RoiWaitPixelOverride())
}
```

## 插件生命周期中的注册窗口

为了保证 API 结构在运行态稳定，registry 写操作必须受生命周期约束。

建议规则如下：

- `onInit`
  - 允许做轻量探测
  - 不建议做正式注册
- `onLoad`
  - 允许注册 API
  - 允许注册 extension
  - 允许注册 override
- `onEnable`
  - 只允许获取和调用 API
  - 不允许继续新增注册
- `onDisable`
  - 只允许清理自身资源

### 结论

注册窗口应当固定在插件管理器进入运行态之前。

换句话说：

- 启动前可构建 API 图
- 启动后只读不写
- 不支持运行期热变更 API 结构

## ApiExtension 设计

### 设计目的

`ApiExtension` 用于扩展现有 API 的能力提供者，而不直接替换整个 API 实现。

推荐语义：

- 注入 provider
- 注入 handler
- 注入额外候选实现
- 不修改 API 契约本身

### 建议定义

```kotlin
interface ApiExtension {
    val targetApiId: String
    val priority: Int
    fun registerInto(registry: MutableApiRegistry)
}
```

示例：

```kotlin
class AtomicVisionExtension : ApiExtension {
    override val targetApiId: String = "vision"
    override val priority: Int = 100

    override fun registerInto(registry: MutableApiRegistry) {
        registry.registerHandler("vision", AtomicVisionHandler())
    }
}
```

注：

`registerHandler(...)` 是示意性接口，具体是否以 handler 形式暴露，可在实现阶段细化。

## ApiOverride 设计

### 设计目的

`ApiOverride` 用于对现有 API 实现做包装、拦截或重载。

它不负责修改命令字符串，而只负责修改 API 行为。

### 为什么不让 override 改命令

命令元数据属于导出层和绑定层语义，必须稳定。

如果 override 可以任意改命令：

- scriptx 绑定会漂移
- 自动导出会不稳定
- 不同插件之间容易出现命令冲突

因此建议：

- `ApiMetadata.command` 是稳定导出前缀
- `ApiCommandMetadata.command` 是稳定方法命令
- `ApiOverride` 只能重载实现，不能修改命令定义

### 建议定义

```kotlin
interface ApiOverride<T : Api> {
    val targetApiId: String
    val priority: Int
    fun override(previous: T, registry: ApiRegistry): T
}
```

### 工作方式

override 使用包装链模式：

```text
DefaultApi
  -> OverrideA
  -> OverrideB
  -> OverrideC
  = FinalApi
```

registry 构建最终 API 时：

- 按优先级排序 override
- 逐层包装前一个实现
- 形成最终 API 实例

### 简短例子

```kotlin
class RoiWaitPixelOverride : ApiOverride<VisionApi> {
    override val targetApiId: String = "vision"
    override val priority: Int = 100

    override fun override(previous: VisionApi, registry: ApiRegistry): VisionApi {
        return object : VisionApi {
            override val metadata: ApiMetadata = previous.metadata

            override fun waitPixel(request: WaitPixelRequest): WaitPixelResponse {
                if (request.strategy == "roi") {
                    return WaitPixelResponse(provider = "plugin_roi")
                }
                return previous.waitPixel(request)
            }
        }
    }
}
```

### override 约束建议

- override 默认应当可组合
- 不建议默认支持“独占式完全替换”
- 若未来需要独占 override，应引入显式冲突策略，而不是默认允许粗暴覆盖

## 命令元数据自注册设计

### 目标

避免在 API 元数据中重复手写命令列表。

### 设计方式

由 `BaseApi.registerCommands(...)` 调用 `command(...)` 辅助方法完成方法命令注册。

例如：

```kotlin
class DefaultVisionApi : AbstractVisionApi(
    metadata = ApiMetadata(
        id = "vision",
        version = "1.0.0",
        command = "vision",
        name = "Vision API",
        description = "图像观测与视觉能力",
    )
) {
    override fun registerCommands(registry: ApiRegistryWriter) {
        command(registry, "samplePixel", "采样单个像素")
        command(registry, "waitPixel", "等待像素命中")
        command(registry, "streamStart", "启动视觉流")
    }
}
```

最终自动注册出：

```text
vision.sample_pixel
vision.wait_pixel
vision.stream_start
```

### 优点

- 减少重复书写
- 方法命令统一继承 API 前缀
- 便于脚本引擎后续自动导出
- 降低实现与元数据漂移风险

## ScriptX 导出适配

该设计为后续 `scriptx` 后端引擎提供了天然导出面。

`ApiRegistry.exportCommands()` 可以直接为脚本绑定生成如下信息：

- API ID
- API 名称
- 方法名
- 命令名
- 说明文字

例如可导出为：

```text
vision.wait_pixel
vision.sample_pixel
system.foreground_app
operation.input_tap
```

从而支撑：

- ScriptX API 自动绑定
- 命令补全
- 帮助文档生成
- 后端桥接代码自动生成

## Session 重构后的位置

重构后 `session` 不再承担插件业务语义入口。

建议结构：

```text
server -> session -> runner -> ApiRegistry -> api -> runtime
plugin -> PluginManager -> JvmPluginContext.registry -> ApiRegistry
```

即：

- `session` 只做协议
- `plugin` 不再依赖 `session` 暴露能力
- `plugin` 与 `runner` 都通过正式 API 触达能力系统

## 对现有结构的影响

### 保留

- `OperationApi`
- `VisionApi`
- `SystemApi`
- `JvmPlugin`
- `JvmPluginLoader`
- `PluginManager`

### 重构

- 为各 API 域补齐统一的 `Api` / `BaseApi` 顶层模型
- 用 `ApiRegistry` 替代当前离散的插件扩展聚合方式
- 将命令导出元数据收敛到 `ApiRegistry`

### 删除

- `SessionCommandPlugin`
- `PluginSessionCommandHandler`
- `PluginHostServices`

插件不再通过 session 私有命令桥参与能力体系。

## 迁移建议

建议按阶段迁移：

### 第一阶段

- 引入 `Api`、`ApiMetadata`、`ApiCommandMetadata`
- 引入 `BaseApi`
- 引入 `ApiRegistry` / `MutableApiRegistry`

### 第二阶段

- 将 `OperationApi` / `VisionApi` / `SystemApi` 纳入统一模型
- 为默认实现补齐命令自注册

### 第三阶段

- 在 `JvmPluginContext` 中注入 `registry`
- 插件改为通过 registry 获取/注册/扩展/重载 API

### 第四阶段

- 将 `session` 彻底收敛为纯协议层
- 删除插件私有 session 命令桥

## 最终结论

本设计稿确认了以下架构方向：

- `ApiRegistry` 是唯一正式 API 注册与查询中心
- API 命令元数据由 API 在注册时自注册，而不是手工维护列表
- 插件通过 `JvmPluginContext.registry` 直接获取、注册、扩展、重载 API
- `ApiOverride` 只负责实现重载，不负责命令名覆盖
- `session` 不再作为插件业务入口层，而只保留协议职责

如果该设计确认通过，下一步即可开始按阶段落实代码改造。
