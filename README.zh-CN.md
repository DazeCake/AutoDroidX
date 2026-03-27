# AutoDroidX

现代化的 Android 应用自动化测试工具集。

> ⚠️警告：本项目目前仍处于快速迭代阶段，任何破坏性 API 变更都不会提前通知。

---

## 基础介绍

> 我们将其简称为 `adx`

`adx` 被设计为一个低侵入、多能力、面向现代 Android 应用的自动化测试工具链。它由多个模块组成，最终为用户提供强大的自动化测试能力。其核心模块 `agent` 的设计灵感来自 [scrcpy](https://github.com/Genymobile/scrcpy)，本质上可以理解为一个 Kotlin 版本的 `scrcpy-server`。

下面这张图可以简要说明它的工作方式。

![structure](docs/pic/structure.png)

下面是同一份架构的 Markdown 可渲染流程图版本：

```mermaid
flowchart TB
    subgraph Device
        App[app_process]
        Agent[Agent]
        App <--> Agent
    end

    subgraph AgentRuntime[ ]
        JNI[JNI]
        ScriptLoader[Script-Loader]
        ScriptX[ScriptX]
        Agent <--> JNI
        JNI <--> ScriptLoader
        ScriptLoader --> ScriptX
    end

    subgraph Server
        Manager[Server / Manager]
        Node1[Agent Instance]
        Node2[Agent Instance]
        Node3[Agent Instance]
        Manager --> Node1
        Manager --> Node2
        Manager --> Node3
    end

    Server -. ADB .-> Agent
    Agent -. ADB .-> Server
```

## 模块

### 🚧 agent

`adx` 的核心模块。所有操作最终都会发送到 `agent`，并由它在 Android 设备上表现为实际事件或系统操作。

### 🗒 server

负责启动和管理 `agent`。同时它也是实例管理中心，用于统一管理多台 Android 设备。

### 🗒 script-loader

一个 C++ 兼容层，用于支持多种脚本的加载与执行，由 [ScriptX](https://github.com/Tencent/ScriptX) 提供支持。

## 本地配置

对于需要真实设备的 Gradle 任务，建议先将项目根目录下的 `autodroidx.properties.example` 复制为 `autodroidx.properties`，再按本机环境修改。

支持的配置项：

```properties
autodroidx.serial=10.0.5.120:5555
autodroidx.adb=/absolute/path/to/adb
autodroidx.java=/absolute/path/to/java
```

任务拆分：

- `./gradlew test`：只跑本地验证，不依赖设备
- `./gradlew device_smoke_test`：只跑真机 smoke 测试
- `./gradlew full_test`：先跑本地验证，再跑真机 smoke 测试
