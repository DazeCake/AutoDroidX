# AutoDroidX

Modern Android application automation testing toolset.

> ⚠️Warning! This project is in fast moving, and any disruptive API changes will not be notified in advance.

---

## Base

> We call it `adx` as abbreviation

adx is designed as a low-intrusive, multi-capability modern Android application automation testing toolkit. It consists of multiple modules, ultimately providing users with powerful automation testing capabilities. The design of its core module, `agent`, is inspired by [scrcpy](https://github.com/Genymobile/scrcpy) (in fact, it is a Kotlin implementation of scrcpy-server).

Here is a picture to briefly explain how it works.

![structure](docs/pic/structure.png)

And here is the same architecture as a Markdown-renderable flowchart:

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

## Module

### 🚧 agent

The core of adx, all operations are ultimately sent to the agent and are finally represented by it to Android devices as events.

### 🗒 server

Start and manage agent. Also instance Management Center allows you to centrally manage multiple Android device. 

### 🗒 script-loader

Cpp compatibility layer that supports multiple script loading. Powered by [ScriptX](https://github.com/Tencent/ScriptX)
