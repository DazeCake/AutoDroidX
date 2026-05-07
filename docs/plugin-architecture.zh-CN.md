# AutoDroidX 插件加载与运行时架构设计

## 文档目标

本文档基于当前 `agent` 实现，整理插件系统的真实加载流程、结构设计和运行时交互关系，作为后续插件能力演进、脚本导出和 server 介入式控制的统一参考。

本文档关注：

- 插件由谁发现、加载、持有和停机
- 插件如何进入 `ApiRegistry` 并改变正式能力面
- 插件运行时如何与 `api / runtime / script / session` 交互
- 当前实现中已经成立的约束，以及这些约束带来的可维护性收益

本文档不讨论：

- 插件市场、远程分发或签名校验
- 运行中热加载、热卸载、热重载
- 插件业务逻辑本身的实现细节

## 当前实现结论

当前代码已经明确了以下边界：

- 插件由 `agent` 直接发现、实例化、持有并执行
- `server` 不参与插件类加载，也不直接执行插件代码
- `AgentSessionManager` 只提供协议入口，不负责插件发现和生命周期推进
- `DefaultPluginManager` 是插件生命周期 owner
- 插件只能通过 `JvmPluginContext.registry` 进入正式能力体系
- 插件管理器自动收集 API 贡献发生在 `onLoad` 之后、`freeze()` 之前
- `ApiRegistry` 在所有插件 `onLoad` 完成后被冻结
- 脚本层只消费冻结后的 `ApiRegistry` 快照，不直接感知插件内部实现

这意味着插件系统当前是一个“启动期收敛、运行期稳定”的模型，而不是一个支持运行时动态插拔的模型。

## 设计目标

- 让插件能力扩展落在稳定的 `ApiRegistry` 边界上
- 把插件加载职责收敛到 `agent` 内部，避免 `server` 污染运行时实现
- 让插件生命周期与脚本生命周期解耦，但通过统一 API 面汇合
- 让插件扩展后的能力可以被脚本层直接消费，而不需要重复编译脚本 binding
- 通过冻结窗口和快照机制控制动态性，避免运行时结构漂移

## 核心对象与职责

| 组件 | 当前职责 | 不负责 |
| --- | --- | --- |
| `AgentSocketServer` | 组装 `ApiRegistry`、基础 API、`ScriptManager`、`PluginManager` 并启动服务 | 不实现插件业务逻辑 |
| `AgentSessionManager` | 接收 `plugin_list` 等协议命令并转发 | 不做插件发现、依赖排序、生命周期推进 |
| `JvmPluginLoader` | 发现插件主类、实例化单例、应用 descriptor override | 不管理生命周期 |
| `DefaultPluginManager` | 管理发现结果、依赖排序、`onInit/onLoad/onEnable/onDisable`、API 贡献注册、停机逆序禁用 | 不直接提供业务 API |
| `JvmPlugin` | 提供插件生命周期回调和扩展实现 | 不直接接触底层 runtime |
| `ApiRegistry` | 正式 API、命令元数据、handler、override 的统一注册中心 | 不负责插件发现 |
| `DefaultScriptManager` / `ScriptRuntimeService` | 从冻结后的 `ApiRegistry` 构造脚本导出快照并驱动脚本执行 | 不感知插件类加载细节 |

## 总体架构图

```mermaid
flowchart LR
    Server["server"]

    subgraph Agent["agent"]
        AgentSocketServer["AgentSocketServer"]
        AgentSessionManager["AgentSessionManager"]
        PluginManager["DefaultPluginManager"]
        PluginLoader["JvmPluginLoader"]
        ResourceLocator["ResourceJvmPluginLocator"]
        JarLocator["JarDirectoryPluginLocator"]
        ApiRegistry["DefaultApiRegistry"]
        OperationApi["OperationApi"]
        VisionApi["VisionApi"]
        SystemApi["SystemApi"]
        ScriptManager["DefaultScriptManager"]
        ScriptRuntime["ScriptRuntimeService"]
        SnapshotFactory["ScriptFacadeSnapshotFactory"]
        RuntimeLayer["runtime providers / runtimes"]

        PluginA["JVM Plugin A"]
        PluginB["JVM Plugin B"]
    end

    Server -->|"session command"| AgentSessionManager
    AgentSocketServer --> ApiRegistry
    AgentSocketServer --> OperationApi
    AgentSocketServer --> VisionApi
    AgentSocketServer --> SystemApi
    AgentSocketServer --> ScriptManager
    AgentSocketServer --> PluginManager

    OperationApi --> ApiRegistry
    VisionApi --> ApiRegistry
    SystemApi --> ApiRegistry

    PluginManager --> PluginLoader
    PluginLoader --> ResourceLocator
    PluginLoader --> JarLocator
    PluginLoader --> PluginA
    PluginLoader --> PluginB

    PluginManager -->|"JvmPluginContext.registry"| ApiRegistry
    PluginA -->|"extension / override / handler"| ApiRegistry
    PluginB -->|"extension / override / handler"| ApiRegistry

    OperationApi --> RuntimeLayer
    VisionApi --> RuntimeLayer
    SystemApi --> RuntimeLayer

    ScriptManager --> ScriptRuntime
    ScriptRuntime --> SnapshotFactory
    SnapshotFactory -->|"frozen registry snapshot"| ApiRegistry
    ScriptRuntime -->|"dispatch through public API"| OperationApi
    ScriptRuntime -->|"dispatch through public API"| VisionApi
    ScriptRuntime -->|"dispatch through public API"| SystemApi
```

## 结构设计思路

### 1. 把“发现”和“生命周期推进”拆开

`JvmPluginLoader` 只做三件事：

- 从 classpath 资源发现插件
- 从 `/data/local/tmp/autodroidx/plugins` 扫描外部 `jar/apk`
- 把候选主类实例化为 `JvmPlugin` 单例

生命周期推进不在加载器里做，而统一由 `DefaultPluginManager` 控制。这样做的好处是：

- 插件发现策略可替换
- 生命周期策略不依赖具体打包形式
- 类加载问题和生命周期问题可分开排查

### 2. 把插件能力收敛到 `ApiRegistry`

插件当前不能直接注册一个“新的并行能力中心”，而是只能通过以下方式改变能力面：

- `ApiRegistryExtensionPlugin.createApiExtensions()`
- `ApiRegistryOverridePlugin.createApiOverrides()`
- 在扩展里注册 `operation / vision / system` handler

这样做的目的不是限制插件，而是保证：

- `runner`、脚本层、插件本身都走同一条正式能力路径
- `runtime` 仍然是底层支撑层，而不是开放边界
- 能力导出、命令元数据、override 应用都能由注册中心统一观察和冻结

### 3. 用冻结窗口控制结构动态性

当前启动顺序是：

1. `AgentSocketServer` 先注册基础 `operation / vision / system` API
2. `DefaultPluginManager.startService()` 发现并加载所有插件
3. 所有插件按依赖顺序执行 `onInit`
4. 所有插件按依赖顺序执行 `onLoad`
5. 在 `onLoad` 后注册 extension / override
6. `DefaultApiRegistry.freeze()`
7. 所有插件执行 `onEnable`

这个顺序的核心价值是：

- `onLoad` 之前，API 结构仍可扩展
- `onEnable` 之后，API 结构视为稳定只读
- 脚本层在此之后生成导出快照，不会受到运行中插件变化影响

需要注意的是，`JvmPluginContext.registry` 在 `onInit` 和 `onLoad` 中都可见。当前代码真正强约束的是：

- 管理器内建的 extension / override 收集发生在 `onLoad` 之后
- `freeze()` 之后再修改 `ApiRegistry` 会失败

因此这里既有“代码约束”，也有“约定约束”：

- 代码约束负责冻结窗口
- 约定约束要求插件把结构修改尽量收敛在 `onLoad`

### 4. 脚本层通过快照而不是重新编译 binding 适配插件变化

当前脚本层不是为每个插件重新生成 native binding，而是走这条路径：

1. 插件在 `freeze()` 之前完成对 `ApiRegistry` 的扩展，约定上收敛在 `onLoad`
2. `ApiRegistry` 冻结
3. `ScriptRuntimeService.start()` 调用 `ScriptFacadeSnapshotFactory`
4. `ScriptFacadeSnapshotFactory` 从 `registry.snapshotMetadata()` 和 `registry.exportCommands()` 生成导出快照
5. `NativeLuaScriptEngineBridge.installFacade()` 把快照安装到 Lua 宿主环境

这样做可以避免：

- 每装一个插件就重编译一轮脚本层 binding
- 插件扩展后脚本导出面和正式命令元数据漂移
- 脚本直接绑定插件私有对象导致 ABI 不稳定

### 5. `server` 仍然只是介入式控制面

`server` 的职责仍然是：

- 部署插件产物到设备
- 拉起 `agent`
- 通过 session 查询插件状态
- 在停机时发出控制意图

`server` 不负责：

- 发现插件主类
- 解析插件依赖
- 控制 `onInit/onLoad/onEnable`
- 生成脚本可见 API

这保持了你之前确认的边界：运行态 owner 在 `agent`，不是在 `server`。

## 插件加载流程图

```mermaid
sequenceDiagram
    participant Boot as AgentSocketServer
    participant Registry as DefaultApiRegistry
    participant PM as DefaultPluginManager
    participant Loader as JvmPluginLoader
    participant Locator as Resource/Jar Locator
    participant Plugin as JvmPlugin

    Boot->>Registry: registerApi(operation)
    Boot->>Registry: registerApi(vision)
    Boot->>Registry: registerApi(system)
    Boot->>PM: startService()
    PM->>Loader: loadAll()
    Loader->>Locator: locate()
    Locator-->>Loader: PluginLoadCandidate[]
    Loader->>Loader: instantiate singleton + apply descriptor override
    Loader-->>PM: LoadedJvmPlugin[]
    PM->>PM: registerLoadedPlugin()
    PM->>PM: resolveLoadOrder()

    loop dependency order
        PM->>Plugin: onInit(context)
        Plugin-->>PM: init complete
    end

    loop dependency order
        PM->>Plugin: onLoad(context)
        Plugin-->>PM: load complete
        PM->>Plugin: createApiExtensions() / createApiOverrides()
        Plugin-->>PM: contributions
        PM->>Registry: registerExtension() / registerOverride()
    end

    PM->>Registry: freeze()

    loop dependency order
        PM->>Plugin: onEnable(context)
        Plugin-->>PM: enabled
    end
```

## 运行时时序图

### 1. 插件在运行时调用正式 API

这个时序说明插件启用后如何与其他模块交互。

```mermaid
sequenceDiagram
    participant Plugin as JvmPlugin
    participant Context as JvmPluginContext
    participant Registry as ApiRegistry
    participant API as Operation/Vision/System API
    participant Runtime as runtime modules

    Plugin->>Context: use context.registry
    Context->>Registry: getApi(...)
    Registry-->>Plugin: resolved API (with overrides applied)
    Plugin->>API: invoke public method
    API->>Runtime: route to provider/runtime
    Runtime-->>API: result
    API-->>Plugin: response
```

这里的关键约束是：

- 插件通过正式 API 调能力
- API 再去选择 handler、provider 或 runtime
- 插件不直接依赖底层 runtime 细节

### 2. 插件扩展能力透出到脚本层

这个时序说明“插件改变了能力面之后，脚本如何稳定看到这些变化”。

```mermaid
sequenceDiagram
    participant Plugin as JvmPlugin
    participant PM as DefaultPluginManager
    participant Registry as DefaultApiRegistry
    participant ScriptRuntime as ScriptRuntimeService
    participant Snapshot as ScriptFacadeSnapshotFactory
    participant Lua as Lua Script
    participant Host as ScriptHostDispatcher
    participant API as Operation/Vision/System API

    Plugin->>PM: createApiExtensions() / createApiOverrides()
    PM->>Registry: registerExtension() / registerOverride()
    PM->>Registry: freeze()

    ScriptRuntime->>Snapshot: create(registry, version)
    Snapshot->>Registry: snapshotMetadata() + exportCommands()
    Registry-->>Snapshot: frozen command metadata
    Snapshot-->>ScriptRuntime: ScriptFacadeSnapshot
    ScriptRuntime->>Lua: installFacade(snapshot)

    Lua->>Host: adx.operation.* / adx.vision.* / adx.system.*
    Host->>Registry: getApi(...)
    Registry-->>Host: resolved API
    Host->>API: invoke mapped command
    API-->>Host: response
    Host-->>Lua: result
```

这一层的维护性收益是：

- 脚本绑定面由命令元数据驱动，而不是由插件代码直出 native binding
- 插件 API 变化先收敛到 `ApiRegistry`
- 脚本运行时拿到的是启动后稳定版本的能力快照

### 3. 停机与逆序禁用

```mermaid
sequenceDiagram
    participant Session as AgentSessionManager
    participant PM as DefaultPluginManager
    participant Plugin as JvmPlugin

    Session->>PM: onSessionShutdown()
    PM->>PM: resolveLoadOrder().asReversed()

    loop reverse dependency order
        PM->>Plugin: onDisable(context)
        Plugin-->>PM: cleanup complete
    end
```

逆序禁用的目的很直接：如果 `plugin-b` 依赖 `plugin-a`，那么停机时必须先停 `plugin-b`，再停 `plugin-a`。

## 当前实现约束

### 1. 当前不支持热加载和热卸载

`DefaultPluginManager.register()` 和 `setEnabled()` 都要求服务状态仍为 `NEW`。一旦 `startService()` 执行完成，再做这类修改会直接报错：

- `Plugin manager service already started; hot load/hot unload is unsupported.`

因此当前插件模型是“启动期收敛，运行期只读”。

### 2. 会话层当前更接近观测面，而不是启动前配置面

当前 `AgentSocketServer` 的启动顺序是先 `pluginManager.startService()`，后创建 `AgentSessionManager`。因此：

- `plugin_list` 可以用于观测当前插件状态
- `plugin_register` / `plugin_set_enabled` 在默认启动链路下不能作为有效的启动前控制入口

这不是文档层面的抽象约束，而是当前代码路径的真实结果。后续如果要把这两个命令变成正式控制面，需要先调整 agent 的启动装配顺序。

### 3. 插件只能改正式 API 面，不能直接改脚本宿主

插件当前不会直接把任意对象注入 Lua。脚本侧看到的仍然是：

- `adx.operation.*`
- `adx.vision.*`
- `adx.system.*`
- `adx.script.*`

这保证了脚本 API 的稳定性，也避免脚本和插件实现细节形成硬耦合。

## 为什么这套设计可维护

可维护性主要来自四个收敛点：

1. 插件发现统一收敛到 `JvmPluginLoader`
2. 生命周期统一收敛到 `DefaultPluginManager`
3. 能力扩展统一收敛到 `ApiRegistry`
4. 脚本导出统一收敛到 `ScriptFacadeSnapshotFactory`

这四个收敛点带来的直接好处是：

- 出问题时能快速判断是“类加载问题”“生命周期问题”“能力注册问题”还是“脚本导出问题”
- 插件扩展不会绕开正式 API 体系
- 脚本层不需要随着插件数量增加而不断追加手写 binding
- `server` 可以继续保持薄控制面，不侵入设备侧运行时实现

## 后续演进建议

- 如果要支持插件启动前配置，应先把 `PluginManager` 的预启动配置入口前置到 `AgentSessionManager` 可达之前
- 如果要支持热加载，必须重新设计 `ApiRegistry.freeze()`、脚本快照失效、运行中依赖图和资源回收问题
- 如果要让插件扩展更多脚本命名空间，应优先扩展命令元数据和导出策略，而不是直接暴露插件内部对象
