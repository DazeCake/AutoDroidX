# AutoDroidX 架构设计

## 概述

本文档定义 AutoDroidX 的目标架构，用于约束后续实现边界，避免能力组织、运行时支撑、协议模型和脚本系统在演进过程中相互污染。

本文档关注：

- `agent` 内部的控制面、能力组织方式和运行时支撑层
- `server` 与 `agent` 的职责边界
- 普通 App 场景、游戏场景和高权限场景下的统一能力模型
- 自动回退、能力探测、权限协同和视觉能力演进路径

本文档不关注：

- 具体命令列表
- 某一阶段的任务拆分
- 某个 provider 的短期实现细节

这些内容应分别进入开发计划和具体实现文档。

## 架构目标

- 以 `api` 作为能力定义与能力组织的唯一中心
- 以 `runtime` 作为运行态实体与共享底座层
- 以 `session_manager` 作为与 `server` 交互的控制面入口
- 以 `runner` 作为结构化 API 调用代理和本地调试测试入口
- 以 `script_manager + ScriptX` 作为脚本执行入口，但脚本只允许通过受控 API facade 调用能力
- 以 `plugin_manager` 区分 API 拓展和运行时/provider 拓展
- 以 `root` 与 `accessibility` 作为双主力能力模块，`shell/adb` 作为最终回退
- 以 `vision` 为独立能力域，并显式拆分为“帧源”和“分析”两层

## 总体分层

```mermaid
flowchart TB
    Agent["agent"]

    Agent --> ControlPlane["控制面"]
    Agent --> ApiLayer["API 层"]
    Agent --> RuntimeLayer["运行时层"]
    Agent --> TransportLayer["传输层"]
    Agent --> InfraLayer["基础设施层"]

    ControlPlane --> SessionManager["会话管理器"]
    ControlPlane --> Runner["runner"]
    ControlPlane --> ScriptManager["脚本管理器"]
    ControlPlane --> PluginManager["插件管理器"]

    ApiLayer --> OperationApi["操作 API"]
    ApiLayer --> VisionApi["视觉 API"]
    ApiLayer --> SystemApi["系统 API"]
    ApiLayer --> ApiCommon["API 公共模型"]

    RuntimeLayer --> AccessibilityRuntime["无障碍运行时"]
    RuntimeLayer --> RootRuntime["Root 运行时"]
    RuntimeLayer --> VisionRuntime["视觉运行时"]
    RuntimeLayer --> ShellRuntime["Shell 回退运行时"]
    RuntimeLayer --> RuntimeCommon["共享运行时支撑"]
```

## Agent 内部结构

```mermaid
flowchart LR
    subgraph Agent["agent"]
        direction LR

        subgraph ControlPlane["控制面"]
            direction TB
            SessionManager["会话管理器"]
            Runner["runner"]
            ScriptManager["脚本管理器"]
            PluginManager["插件管理器"]
        end

        subgraph ApiLayer["API 层"]
            direction TB
            OperationApi["操作 API"]
            VisionApi["视觉 API"]
            SystemApi["系统 API"]
            ApiCommon["API 公共模型"]
        end

        subgraph ApiInternal["API 内部"]
            direction TB
            Registry["注册表"]
            Router["路由器"]
            Fallback["回退链"]
        end

        subgraph RuntimeLayer["运行时层"]
            direction TB
            AccessibilityRuntime["无障碍运行时"]
            RootRuntime["Root 运行时"]
            VisionRuntime["视觉运行时"]
            ShellRuntime["Shell 回退运行时"]
        end
    end

    SessionManager -->|"server 指令 / 生命周期调度"| Runner
    SessionManager -->|"脚本生命周期管理"| ScriptManager
    SessionManager -->|"插件生命周期管理"| PluginManager

    Runner -->|"结构化 API 调用"| OperationApi
    Runner -->|"结构化 API 调用"| VisionApi
    Runner -->|"结构化 API 调用"| SystemApi

    ScriptManager -->|"ScriptX 绑定后调用"| OperationApi
    ScriptManager -->|"ScriptX 绑定后调用"| VisionApi
    ScriptManager -->|"ScriptX 绑定后调用"| SystemApi

    PluginManager -->|"API 拓展"| OperationApi
    PluginManager -->|"API 拓展"| VisionApi
    PluginManager -->|"运行时/provider 拓展"| Router

    Registry --> Router
    Router --> Fallback

    OperationApi --> Router
    VisionApi --> Router
    SystemApi --> Router

    Router --> AccessibilityRuntime
    Router --> RootRuntime
    Router --> VisionRuntime
    Router --> ShellRuntime
```

## 关键职责

### `session_manager`

`session_manager` 是控制面入口，其职责限定为：

- 与 `server` 建立和维护会话
- 接收 `server` 指令
- 将结构化 API 调用转交给 `runner`
- 通知 `script_manager` 和 `plugin_manager` 执行主动生命周期管理
- 维护会话状态和回调桥接

`session_manager` 不直接执行能力，也不直接调用底层实现。

### `runner`

`runner` 的职责限定为：

- 作为 `server` 主动 API 调用的统一代理入口
- 作为后期本地调试、脚本开发测试和 API 冒烟测试工具
- 对 API 输入输出进行结构化封装
- 汇总结果、错误和执行元数据

`runner` 不负责脚本执行。脚本由 `script_manager + ScriptX` 直接运行，并通过受控 API facade 调用能力。

### `script_manager`

`script_manager` 的职责限定为：

- 管理脚本注册、加载和卸载
- 管理脚本运行时上下文
- 通过 `ScriptX` 运行脚本
- 管理脚本生命周期：
  - load
  - init
  - run
  - cancel
  - dispose

脚本只允许通过受控 API facade 使用能力，不允许直接访问底层实现。

### `plugin_manager`

插件分为两类：

- API 拓展插件
  - 扩展 `operation`、`vision` 或 `system` API
  - 提供高层 helper、领域封装或脚本便利能力
- 运行时/provider 拓展插件
  - 为某个 API 能力注册新的底层实现
  - 扩展视觉分析器、OCR provider、detector provider 或 native provider

插件不能直接覆盖核心 API，只能通过正式扩展点注册。

## API 作为能力中心

### API 分类

API 是能力定义、能力组织和能力输入输出的唯一中心。

建议分为三类：

- `operation`
- `vision`
- `system`

### `operation` API

面向普通交互和自动化操作：

- 点输入：
  - `tap_point`
  - `swipe_path`
  - `long_press`
  - `multi_touch`
- 节点动作：
  - `find_node`
  - `wait_node`
  - `click_node`
  - `scroll_to_node`
- 文本输入：
  - `set_text`
  - `clear_text`
  - `append_text`
- 应用控制：
  - `launch_app`
  - `stop_app`
  - `foreground_app`
- 状态查询：
  - `current_activity`
  - `ui_snapshot`

### `vision` API

面向图像、像素和后续推理场景：

- `capture_frame`
- `capture_region`
- `sample_pixel`
- `sample_region`
- `match_template`
- `run_ocr`
- `run_detector`

### `system` API

面向设备和系统能力：

- `device_info`
- `display_metrics`
- `rotation`
- `package_state`
- `settings`
- `accessibility_state`
- `root_state`

## API 内部结构

每类 API 的内部都允许存在三类内部组件：

- `router`
- `registry`
- `fallback`

它们是 API 的内部实现支撑，而不是独立能力层。

### `registry`

注册表负责维护：

- 哪些 provider 当前可用
- 哪些运行时当前健康
- 当前设备具备哪些能力
- 某些高权限能力是否已经退化

### `router`

路由器负责：

- 根据 API 动作选择合适实现
- 根据当前状态决定是否降级
- 将结果统一归一化

### `fallback`

回退链负责定义某个 API 的执行顺序，例如：

- `click_node`
  - 无障碍语义点击
  - root 几何点击
  - shell 几何点击
- `capture_frame`
  - root 帧源
  - shell 截图

## Runtime 作为共享支撑层

`runtime` 是运行态实体与跨能力共享底座层，不承担能力定义职责。

建议分为：

- `runtime/accessibility`
- `runtime/root`
- `runtime/vision`
- `runtime/shell`
- `runtime/common`

### `runtime/accessibility`

负责：

- Android 无障碍服务本体
- 窗口树缓存
- 节点查找
- 手势派发
- 无障碍事件流

### `runtime/root`

负责：

- root 可用性探测
- root 命令执行
- 高性能输入桥接
- 无障碍主动启用
- 特权系统操作

### `runtime/vision`

负责：

- 帧流水线
- 帧缓存
- ROI 处理
- 分析调度
- 推理桥接

### `runtime/shell`

负责：

- shell 命令执行
- shell/adb 回退
- `uiautomator dump` 回退
- 截图回退

## Root 与 Accessibility 的双主力设计

普通 App 与游戏场景需要两条互补主线：

- `accessibility`
  - 语义节点
  - 元素级动作
  - 页面等待
  - 文本输入
- `root`
  - 高性能输入
  - 高权限系统操作
  - 主动启用无障碍
  - 高速视觉采集

二者关系：

- 无障碍负责“理解页面和操作元素”
- root 负责“高性能输入和高权限支撑”
- shell/adb 负责最终回退

## 视觉能力分层

视觉能力必须拆成两层：

- 帧源层
- 分析层

### 帧源层

负责拿到图像或帧：

- root 帧源
- shell 截图帧源
- 后续 native 高速帧源

### 分析层

负责消费帧：

- 像素采样
- 颜色匹配
- 模板匹配
- OCR adapter
- detector adapter

当前阶段默认优先支持“按需抓帧”，后续再扩展连续帧流。

## Shell / ADB 的定位

`shell/adb` 不是主执行路径，只承担：

- 最终回退
- 调试与恢复
- 某些能力未实现时的兼容路径

它不应再作为长期主力实现。

## Server 与 Agent 的边界

### `server`

负责：

- 设备发现
- 会话管理
- 指令下发
- 编排
- 结果汇总
- 集群控制

### `agent`

负责：

- 设备端能力执行
- provider 路由与回退
- 视觉采集与分析
- 脚本运行
- 插件扩展

`server` 不承担高频视觉处理和底层输入实现。

## 包结构建议

```text
agent
├─ core
├─ session
├─ runner
├─ script
├─ plugin
├─ api
│  ├─ operation
│  ├─ vision
│  ├─ system
│  └─ common
├─ runtime
│  ├─ accessibility
│  ├─ root
│  ├─ vision
│  ├─ shell
│  └─ common
├─ transport
├─ nativebridge
├─ infra
└─ utils
```

## 架构约束

- `api` 是能力组织中心，不得再平行引入第二套能力定义层
- `runtime` 只承载运行态实体和共享底座，不承载对外能力定义
- `session_manager` 不直接执行能力
- `runner` 不执行脚本
- 脚本只能通过受控 API facade 访问能力
- 插件只能通过正式扩展点扩展能力
- 每个 API 都必须显式定义 provider 路由和回退策略
- 高权限能力只能通过 API 间接暴露，脚本和插件不得直接获取 root shell
- 协议模型、内部 API 模型和脚本模型必须保持边界分离

## 与开发计划的关系

本文件定义稳定架构边界。阶段拆分、实施顺序、验收标准和延后事项应进入：

- `docs/development-plan.md`
- `docs/development-plan.zh-CN.md`
