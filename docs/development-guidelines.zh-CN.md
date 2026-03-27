# AutoDroidX 开发规范

## 目的

本文档用于约束后续开发行为，减少边界漂移、实现偷懒和架构反复返工。

本文档是强约束，不是建议清单。

## 总则

- 以 `docs/architecture.zh-CN.md` 和 `docs/architecture.md` 作为架构边界的最高依据
- 以 `api` 作为能力定义与能力组织中心
- 以 `runtime` 作为运行态实体与共享底座层
- 任何新增能力都必须优先确定所属 API 域，再决定运行时支撑和底层实现
- 不允许为了短期交付绕过既定路由和回退机制

## 包与边界规范

### `api`

`api` 只负责：

- 能力定义
- 输入输出模型
- 路由
- 回退策略
- 结果归一化

`api` 不负责：

- 持有长生命周期系统状态
- 管理 Android Service 生命周期
- 直接暴露协议模型

### `runtime`

`runtime` 只负责：

- 长生命周期运行态实体
- 被多个 API 复用的共享底座
- Android 系统能力桥接
- root、accessibility、vision、shell 的公共执行支撑

`runtime` 不负责：

- 对外能力定义
- 新增独立业务语义
- 绕过 API 直接暴露可调用能力给脚本或插件

### `session`

`session_manager` 只做：

- 和 `server` 通信
- 指令接收
- 生命周期协调
- 将主动 API 调用转给 `runner`

`session_manager` 不允许：

- 直接调用底层实现
- 在内部私自拼接回退逻辑
- 与脚本执行逻辑耦合

### `runner`

`runner` 只做：

- 结构化 API 输入输出代理
- server 主动调用的统一执行入口
- 本地调试和 API 测试入口

`runner` 不允许：

- 执行脚本
- 维护 provider 状态
- 维护长期系统资源

### `script`

脚本系统必须满足：

- 脚本只能通过受控 API facade 调用能力
- 脚本不能直接访问 `runtime`
- 脚本不能直接访问 root shell 或 shell executor
- 脚本模型不得污染协议模型和内部 API 模型

### `plugin`

插件必须明确区分：

- API 拓展插件
- runtime/provider 拓展插件

插件不允许：

- 直接覆盖核心 API
- 直接访问未公开内部实现
- 在未声明 capability metadata 的情况下注册 provider

## 能力实现规范

### API 优先

新增能力时必须先回答：

1. 该能力属于 `operation`、`vision` 还是 `system`
2. 该能力对外 API 是什么
3. 输入输出模型是什么
4. 默认路由顺序是什么
5. 回退条件是什么

在此之前，不允许直接写具体实现。

### 回退链强制显式定义

每个 API 能力必须显式定义：

- 首选 provider
- 降级 provider
- 最终回退 provider
- 不可用时的错误码

不得出现“当前先这么写，后面再统一”的临时实现。

### 共享逻辑必须抽到 `runtime`

以下类型的重复实现不得散落在多个 API 目录中：

- root 权限探测
- root 命令执行
- shell 命令执行
- 无障碍节点查询
- 窗口树缓存
- 帧缓存与 ROI 裁剪

这些必须抽到 `runtime` 作为共享底座。

### Shell / ADB 只能作为回退

除非明确写入架构文档中的短期兼容路径，否则：

- 不得把 shell/adb 作为新的主实现
- 不得用 shell/adb 跳过应在 agent 内完成的能力设计

如果某个能力当前只能用 shell/adb 实现，必须在代码和文档中标记为：

- fallback only
或
- temporary compatibility path

## Root 与 Accessibility 协同规范

- `root` 与 `accessibility` 是双主力模块
- `root` 负责高性能输入、高权限操作和无障碍启用支撑
- `accessibility` 负责语义 UI 查询、节点动作和页面观察
- `shell/adb` 只做最终回退

新增功能时，不得只实现 root 路径而完全不考虑 accessibility 的协同位点。

## 视觉能力规范

- 视觉能力必须拆分为“帧源”和“分析”
- 不允许把 OCR、YOLO、像素采样和截图逻辑混写在同一个类中
- 第一阶段默认按需抓帧
- 后续连续帧流必须建立在统一帧生命周期模型之上

## 模型边界规范

以下模型必须分离：

- 协议模型
- 内部 API 模型
- 脚本模型
- 插件元模型

不得为了省事直接复用协议模型作为内部 API 模型。

## 错误与结果规范

所有对外 API 都必须返回统一结构化结果：

- 成功结果
- 失败结果
- provider 信息
- 是否发生降级
- 关键执行元数据

不得返回“只够当前调用点勉强使用”的临时 Map 或零散字符串。

## 日志与指标规范

- 关键路由决策必须打结构化日志
- 发生 provider 降级时必须记录原因
- 关键能力必须记录耗时指标
- 运行时公共支撑层必须提供统一日志和指标入口

## 临时实现规范

允许临时实现，但必须同时满足：

- 标注作用范围
- 标注回退地位
- 标注替换目标
- 标注退出条件

不得引入“看起来能跑、但不说明边界”的匿名临时代码。

## 评审检查清单

每次新增能力或大改时，至少检查以下问题：

1. API 归属是否明确
2. 是否定义了路由和回退
3. 是否错误把共享逻辑写进单个能力目录
4. 是否让脚本或插件绕过 API facade
5. 是否把协议模型污染进内部实现
6. 是否引入了新的硬编码主路径
7. 是否记录了 provider 降级信息

## 文档同步要求

出现以下任一情况时，必须同步文档：

- 新增一级 API 域
- 新增运行时支撑模块
- 改变 provider 主次关系
- 引入新的高权限能力
- 引入新的视觉分析器类型
- 改变脚本或插件的边界

需同步更新的文档包括：

- `docs/architecture.zh-CN.md`
- `docs/architecture.md`
- `docs/development-plan.zh-CN.md`
- `docs/development-plan.md`
