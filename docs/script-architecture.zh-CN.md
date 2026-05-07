# AutoDroidX 脚本层架构设计

## 概述

本文档定义 AutoDroidX 脚本层的正式架构，目标是引入 `ScriptX + Lua backend` 作为设备侧脚本宿主，同时不破坏现有的 `api / runtime / plugin / session / runner` 边界。

本文档重点回答以下问题：

- 脚本应当运行在什么位置
- 脚本生命周期由谁拥有和驱动
- `server` 对脚本的控制边界在哪里
- 插件加载到 `agent` 后带来的 API 动态变化，如何在不重复编译脚本绑定代码的前提下安全暴露给脚本
- 脚本如何通过受控 facade 调用正式 API，而不是绕过架构边界直接访问底层实现

## 架构目标

- 以 `agent` 作为脚本执行的唯一宿主
- 以 `agent` 作为脚本生命周期的唯一 owner
- 以 `server` 作为脚本生命周期的介入式控制面，而不是状态机 owner
- 以 `ScriptX + Lua backend` 作为首版脚本执行引擎
- 以 `ApiRegistry` 作为脚本能力导出的唯一正式来源
- 以运行时导出快照避免插件扩展导致的重复编译与 binding 漂移
- 以 `adx.script`、`adx.operation`、`adx.vision`、`adx.system` 作为首批脚本可见能力域

## 总体原则

- `server` 不执行脚本
- `server` 不拥有脚本状态机
- `server` 只发送控制意图和查询请求
- `agent` 解释控制意图并驱动脚本状态机
- 脚本只能通过受控 facade 调用正式 API
- 插件注册到 `ApiRegistry` 不等于自动对脚本开放
- 脚本导出面必须在 `ApiRegistry.freeze()` 之后生成不可变快照

## 分层关系

```text
server
  -> session command
    -> agent script control api
      -> ScriptManager
        -> ScriptRuntimeService
          -> ScriptEngineBridge
            -> ScriptX + Lua backend

script
  -> adx.script
  -> adx.operation
  -> adx.vision
  -> adx.system
```

## 职责边界

### `server`

`server` 只负责：

- 注册脚本
- 请求加载脚本
- 请求启动脚本
- 请求取消脚本
- 请求释放脚本
- 查询脚本状态和脚本列表

`server` 不负责：

- 推进脚本状态机
- 执行脚本
- 解释脚本内部生命周期语义
- 为脚本动态生成 binding 代码

### `session_manager`

`session_manager` 只负责协议分发：

- 接收脚本相关命令
- 转发给脚本控制面
- 返回结构化状态结果

`session_manager` 不直接执行脚本逻辑。

### `script_manager`

`script_manager` 是脚本控制面入口，职责限定为：

- 管理脚本定义与脚本记录
- 提供控制命令入口
- 对外暴露脚本快照和状态查询
- 将控制意图转交给 `ScriptRuntimeService`

`script_manager` 不直接持有引擎细节，也不直接暴露 native backend。

### `ScriptRuntimeService`

`ScriptRuntimeService` 是脚本生命周期的真正 owner，其职责限定为：

- 持有脚本状态机
- 创建和释放脚本执行上下文
- 创建和释放脚本引擎实例
- 管理执行线程、取消令牌和清理钩子
- 响应脚本内部的正常退出、异常失败和主动取消
- 生成脚本运行期能力快照

所有正式状态迁移都必须在 `ScriptRuntimeService` 内发生。

### `ScriptEngineBridge`

`ScriptEngineBridge` 是 Kotlin 与 native 层之间的唯一桥接接口，职责限定为：

- create runtime
- load source
- install bindings
- start entry
- interrupt execution
- dispose runtime

`ScriptEngineBridge` 不做业务路由，不直接解释 AutoDroidX 的 API 语义。

### `ScriptX + Lua backend`

native 层只负责：

- 引擎生命周期
- Lua table / function 注册
- 值转换
- 入口执行
- 取消检查
- 异常与栈信息回传

native 层不得成为业务能力中心。

## 生命周期 ownership

脚本生命周期的唯一 owner 是 `agent`。

这意味着：

- `server` 只能发送控制意图
- 脚本只能表达生命周期意图
- 只有 `agent` 能落正式状态

生命周期控制信号来源分两类：

1. 外部介入式控制

- `script_load`
- `script_start`
- `script_cancel`
- `script_dispose`

2. 脚本内部宿主意图

- 正常结束
- 主动取消
- 异常失败
- dispose hook 执行完成

两类信号最终都由 `ScriptRuntimeService` 解释并驱动状态迁移。

## 正式状态机

建议将脚本状态机定义为：

```text
REGISTERED
  -> LOADING
  -> LOADED
  -> INITIALIZING
  -> INITIALIZED
  -> STARTING
  -> RUNNING
  -> COMPLETED
  -> CANCELLING
  -> CANCELLED
  -> DISPOSING
  -> DISPOSED
  -> FAILED
```

状态语义：

- `REGISTERED`
  - 已登记脚本定义，但尚未创建引擎
- `LOADING`
  - 正在读取脚本源、创建 runtime
- `LOADED`
  - runtime 已就绪，脚本源已装入
- `INITIALIZING`
  - 正在安装 facade 和宿主上下文
- `INITIALIZED`
  - 脚本宿主准备完成
- `STARTING`
  - 准备进入入口函数
- `RUNNING`
  - 脚本正在执行
- `COMPLETED`
  - 脚本自然结束
- `CANCELLING`
  - 正在协作式中断
- `CANCELLED`
  - 取消完成
- `DISPOSING`
  - 正在释放资源
- `DISPOSED`
  - 引擎、线程、上下文均已释放
- `FAILED`
  - 执行链路中发生未恢复异常

### 迁移规则

- 外部不得直接指定目标状态
- 外部只能触发控制动作
- `ScriptRuntimeService` 负责判断当前状态下某个动作是否合法
- 非法状态迁移必须返回结构化错误

## 正式控制命令

脚本正式控制命令应为：

- `script_register`
- `script_load`
- `script_start`
- `script_cancel`
- `script_dispose`
- `script_status`
- `script_list`

`script_update` 不应作为正式生命周期入口。

建议将 `script_update` 定位为：

- 临时兼容接口
或
- 调试接口

后续应逐步降级甚至移除。

## 脚本内部宿主 API

首版应为脚本提供 `adx.script` 域，用于表达脚本自身生命周期意图和宿主交互，而不是直接修改状态机。

建议首批方法：

- `adx.script.id()`
- `adx.script.state()`
- `adx.script.exit(result?)`
- `adx.script.cancel(reason?)`
- `adx.script.sleep(ms)`
- `adx.script.is_cancelled()`
- `adx.script.on_dispose(fn)`
- `adx.script.log(level, message)`
- `adx.script.metadata()`

语义约束：

- `exit()` 表达正常结束意图
- `cancel()` 表达脚本主动取消意图
- `on_dispose()` 注册清理回调
- 真正状态落点仍由 `agent` 驱动

## 受控脚本 facade

脚本可见能力首版分为四组：

- `adx.script`
- `adx.operation`
- `adx.vision`
- `adx.system`

脚本 facade 必须满足：

- 不暴露 `runtime`
- 不暴露 root shell executor
- 不暴露 shell command executor
- 不暴露未声明导出的插件内部实现

脚本 facade 的实现模型：

- facade 层做脚本语义适配
- 统一走正式 API
- 统一做参数解码和错误归一化

## 插件扩展与动态 API 暴露

这是脚本层设计中的关键问题。

### 目标

当插件加载到 `agent` 后，插件可以改变 `ApiRegistry` 中的 API 图，但脚本层不能因为每次插件变化都重新编译一套新的 binding 代码。

### 正式策略

采用：

- `ApiRegistry` 运行时注册
- `ApiRegistry.freeze()` 后生成导出快照
- `ScriptRuntimeService` 基于快照安装脚本 facade

而不是：

- 为每个插件生成新的 Lua binding 代码
- 为每次 API 变化重新编译 native 桥

### 核心原则

- 插件对 API 的变更不触发脚本 binding 代码重编译
- native 层只提供稳定宿主接口
- 动态变化只发生在 Kotlin registry 和脚本导出快照层

### 导出链路

```text
plugin
  -> ApiRegistry
    -> ApiRegistry.freeze()
      -> ScriptExportPolicy
        -> ScriptFacadeSnapshot
          -> ScriptRuntimeService.installFacade(snapshot)
            -> script runtime
```

### `ApiRegistry` 与脚本导出的关系

`ApiRegistry` 中存在某个 API，不代表脚本自动可见。

脚本暴露前必须再经过一层导出策略：

- `ScriptExportPolicy`
或
- `ScriptFacadeRegistry`

其职责为：

- 过滤哪些 API 域允许暴露给脚本
- 过滤哪些方法允许暴露给脚本
- 决定导出名
- 决定说明文字
- 决定可见级别

### 导出可见级别

建议引入脚本可见性模型：

- `internal`
  - 仅 agent / plugin 内部使用
- `public`
  - 正式对脚本开放
- `experimental`
  - 非默认开放，需要显式启用

### 插件如何进入脚本层

插件扩展 API 后，如果希望能力进入脚本层，必须显式声明脚本导出元数据。

例如可引入：

```kotlin
data class ScriptExportMetadata(
    val apiId: String,
    val methodName: String,
    val exportName: String,
    val visibility: String,
    val description: String? = null,
)
```

或插件接口：

```kotlin
interface ScriptFacadeExtensionPlugin {
    fun scriptExports(): List<ScriptExportMetadata>
}
```

这样可以保证：

- 插件注册到 `ApiRegistry` 不会自动裸露给脚本
- 插件脚本导出是显式行为
- 脚本导出面可审计、可过滤、可稳定生成

## 导出快照与实例稳定性

为了避免运行中的脚本被插件变化破坏，脚本 facade 不能直接引用可变中的 registry 图。

必须使用不可变快照。

建议规则：

- 基础 API 注册完成
- 插件加载并完成扩展注册
- `ApiRegistry.freeze()`
- 生成 `ScriptFacadeSnapshot`
- 脚本实例加载时绑定这份 snapshot

这样：

- 每个脚本实例都看到稳定的能力面
- 运行中的脚本不受后续插件变化影响
- 新的插件变化只影响后续新启动的脚本实例

## `server` 的介入式控制原则

`server` 对脚本的控制必须是介入式而不是拥有式。

允许：

- 请求脚本进入某个动作
- 查询脚本当前状态
- 取消或释放失控脚本

不允许：

- 远程直接写脚本状态
- 远程决定脚本内部具体迁移路径
- 远程修改脚本导出面

## 首批实现范围

首批实现建议只覆盖最小可运行闭环：

- `ScriptX + Lua backend` 接入设计
- `ScriptRuntimeService` 状态机骨架
- `ScriptEngineBridge` 稳定接口
- 正式控制命令：
  - `script_register`
  - `script_load`
  - `script_start`
  - `script_cancel`
  - `script_dispose`
  - `script_status`
  - `script_list`
- 首批 facade：
  - `adx.script`
  - `adx.operation`
  - `adx.vision`
  - `adx.system`
- 插件扩展后的运行时导出快照模型

## 首批非目标

首批不追求以下能力：

- 热加载插件后动态修改已运行脚本的能力面
- 全自动反射式导出所有 API 方法
- 多后端脚本引擎并存
- 分布式脚本调度
- server 侧脚本执行

## Lua 示例

首份 Lua 示例已放在：

- `docs/examples/lua/basic-script.lua`
- `docs/examples/lua/benchmark-color-reaction.lua`
- `docs/script-e2e.zh-CN.md`
- `docs/lua-benchmark-color-reaction.zh-CN.md`

该示例覆盖了当前一稿已经正式接通的能力：

- `adx.script.id()`
- `adx.script.metadata()`
- `adx.script.state()`
- `adx.script.log(level, message)`
- `adx.script.now_ms()`
- `adx.script.on_dispose(fn)`
- `adx.script.sleep(ms)`
- `adx.script.is_cancelled()`
- `adx.script.exit(detail)`
- `adx.script.cancel(detail)`
- `adx.system.health(payload)`
- `adx.system.foreground_app()`
- `adx.operation.launch_app(payload)`

这份示例的定位是：

- 作为脚本宿主行为样例
- 作为后续真机联调时的最小脚本入口
- 作为后续扩展 `vision` / `system` / `operation` facade 的回归样本

## 最终结论

本设计确认以下方向：

- 脚本只运行在 `agent`
- 脚本生命周期的唯一 owner 是 `agent`
- `server` 只做介入式生命周期控制
- `ScriptRuntimeService` 是脚本状态机中心
- `ScriptX + Lua backend` 是首版脚本宿主
- 脚本能力通过 `ApiRegistry.freeze()` 后的导出快照生成
- 插件扩展不会触发脚本 binding 代码重编译
- 插件 API 不会自动裸露给脚本，必须经过显式导出策略

如果该设计确认通过，下一步应按本文定义拆分实现代码，并将现有的临时 `script_update` 模型降级为兼容调试路径。
