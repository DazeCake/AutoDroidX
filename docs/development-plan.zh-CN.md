# AutoDroidX 开发计划

## 概述

本文档定义 AutoDroidX 的实施顺序、阶段目标和验收标准。

架构边界、模块职责和包结构不再由本文件承载，请统一以以下文档为准：

- `docs/architecture.zh-CN.md`
- `docs/architecture.md`
- `docs/development-guidelines.zh-CN.md`
- `docs/development-guidelines.md`

## 当前阶段判断

按当前代码状态，项目大致处于：

- 阶段 1：已完成
- 阶段 2：已完成
- 阶段 3：进行中
- 阶段 4 及之后：未开始

说明：

- 当前已具备单设备启动、主机到设备会话、结构化命令执行、基础输入、应用控制、截图、UI dump 和部分基于 UI dump 的高阶能力
- 但设备侧尚未切换到“以 API 为中心、以 runtime 为支撑、以 root 与 accessibility 为双主力、以视觉能力为独立能力域”的正式架构

## 实施总目标

- 将当前原型演进为稳定的 Android 自动化执行平台
- 以 `agent` 作为设备侧能力执行核心
- 以 `server` 作为控制面、编排面和集群面
- 支持普通 App 场景与游戏场景的统一自动化能力模型
- 支持低授权、高权限和最终回退三类执行路径共存

## 阶段划分

项目按七个阶段实施：

1. 基础骨架与运行时引导
2. 主机到设备的通信与控制面
3. Agent 架构收敛与能力中心重构
4. Root 与 Accessibility 双主力能力落地
5. 视觉能力底座与分析接口
6. 脚本运行时与插件系统
7. 多设备编排、测试与交付

## 阶段 1：基础骨架与运行时引导

### 目标

建立稳定、可观测、可诊断的单设备启动闭环。

### 当前状态

已完成。

### 已交付

- `agent` 启动路径
- 结构化启动日志
- 运行元数据输出
- 基础错误模型

### 验收标准

- 单台设备可稳定启动 agent
- 启动结果成功或失败可确定性判断
- 初始化失败可通过日志与退出状态清晰暴露

## 阶段 2：主机到设备的通信与控制面

### 目标

建立 `server -> agent` 的正式控制闭环。

### 当前状态

已完成。

### 已交付

- `server` 模块初版
- 基于 socket 的 host-device 控制链路
- 会话建立与超时处理
- 结构化请求响应协议

### 验收标准

- `server` 能启动 agent 并建立会话
- 主机能发送结构化命令并收到结构化响应
- 断连与超时有明确处理逻辑

## 阶段 3：Agent 架构收敛与能力中心重构

### 目标

将当前命令驱动式实现，收敛为以 `api` 为中心、以 `runtime` 为支撑的正式内部架构。

### 范围

- 明确 `session_manager`、`runner`、`script_manager`、`plugin_manager` 的控制面职责
- 以 `api` 作为能力组织中心，建立：
  - `operation`
  - `vision`
  - `system`
- 将共享底层能力收敛进 `runtime`
- 在 API 内部建立：
  - registry
  - router
  - fallback
- 将现有能力逐步迁移到新结构，而不是继续在旧命令层上横向扩展

### 交付物

- 独立架构文档
- 独立开发规范文档
- 新包结构骨架
- 第一批迁移完成的 API 域

### 验收标准

- 新增能力必须先归属到某个 API 域
- 共享逻辑不再散落在多个能力目录中
- `session_manager` 不直接执行能力
- `runner` 只承担结构化 API 调用代理和本地调试职责

## 阶段 4：Root 与 Accessibility 双主力能力落地

### 目标

建立普通 App 场景与高权限场景的正式执行主线。

### 范围

- 落地 `runtime/accessibility`
- 落地 `runtime/root`
- 明确 root 与 accessibility 的协同状态机
- 支持 root 主动启用无障碍
- 将 `operation` API 的主路径从 shell/adb 迁移到：
  - accessibility
  - root
  - shell/adb fallback

### 交付物

- 正式无障碍运行时
- 正式 root 运行时
- API 级 provider 路由与回退链

### 验收标准

- 普通 App 的元素级操作优先走无障碍路径
- 高权限输入优先走 root 路径
- root 与无障碍失效时能自动回退到 shell/adb

## 阶段 5：视觉能力底座与分析接口

### 目标

建立面向游戏场景和后续推理能力的视觉底座。

### 范围

- 将视觉能力拆分为：
  - 帧源层
  - 分析层
- 建立按需抓帧路径
- 实现：
  - `capture_frame`
  - `capture_region`
  - `sample_pixel`
  - `sample_region`
- 为 OCR 和 detector 预留稳定接口

### 交付物

- `vision` API 初版
- `runtime/vision` 初版
- 统一帧模型与区域模型

### 验收标准

- 设备侧能完成结构化帧采集
- 分析能力能消费统一帧模型
- 视觉路径不再直接绑定单一截图实现

## 阶段 6：脚本运行时与插件系统

### 目标

引入动态执行与可扩展能力，而不破坏架构边界。

### 范围

- 使用 `ScriptX + Lua backend` 运行脚本
- 建立 `Kotlin 控制面 + Native Lua 宿主 + 受控 API facade` 的脚本执行模型
- 建立脚本运行时服务与生命周期命令：
  - `script_load`
  - `script_start`
  - `script_cancel`
  - `script_dispose`
- 基于 `ApiRegistry` 导出脚本可见能力面
- 首批落地：
  - `adx.operation`
  - `adx.vision`
  - `adx.system`
- 建立插件系统：
  - API extension
  - runtime/provider extension
- 管理脚本与插件生命周期

### 交付物

- `script_manager` 正式运行时
- `ScriptEngineBridge` JNI 层与 Native Lua 宿主
- Lua 样例脚本与受控 facade 适配器
- 插件注册和生命周期系统
- 样例脚本与样例插件

### 验收标准

- Lua 脚本可调用受控 API
- 脚本生命周期可通过正式命令控制，而不是仅靠手工状态更新
- ScriptX backend 细节被限制在 native bridge 内，不泄漏到控制面
- 插件可通过扩展点注册
- 脚本和插件不能直接绕过 API 访问底层实现

## 阶段 7：多设备编排、测试与交付

### 目标

将项目升级为可持续开发的自动化平台。

### 范围

- 多设备会话管理
- 任务隔离和调度
- 单元测试、集成测试、设备烟雾测试分层
- 构建、文档和交付流程收敛

### 交付物

- 多设备编排能力
- 完整测试分层
- 稳定交付链路

### 验收标准

- 多设备任务互不干扰
- 本地测试与设备测试职责分离
- 架构文档、开发规范和开发计划保持同步
