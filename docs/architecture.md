# AutoDroidX Architecture

## Overview

This document defines the target architecture of AutoDroidX. It exists to keep implementation boundaries stable while the project evolves from prototype code into a real automation platform.

This document covers:

- the internal structure of `agent`
- the responsibility split between `server` and `agent`
- the capability model for app automation, game automation, and privileged execution
- routing, fallback, capability probing, and visual processing evolution

This document does not cover:

- command inventories
- phase-by-phase delivery tasks
- short-term implementation details of a specific provider

Those belong in the development plan and implementation documents.

## Architecture Goals

- use `api` as the single center for capability definition and capability organization
- use `runtime` as the layer for long-lived runtime entities and shared execution support
- use `session_manager` as the control-plane entry point for `server` interaction
- use `runner` as the structured API-call proxy and local debugging entry point
- use `script_manager + ScriptX` as the script execution path, while restricting scripts to controlled API facades
- distinguish API extensions from runtime/provider extensions in the plugin system
- treat `root` and `accessibility` as the two primary execution pillars, with `shell/adb` as the final fallback
- keep `vision` as a first-class capability domain, explicitly split into frame sources and analysis

## High-Level Layers

```mermaid
flowchart TB
    Agent["agent"]

    Agent --> ControlPlane["control plane"]
    Agent --> ApiLayer["api layer"]
    Agent --> RuntimeLayer["runtime layer"]
    Agent --> TransportLayer["transport layer"]
    Agent --> InfraLayer["infrastructure layer"]

    ControlPlane --> SessionManager["session_manager"]
    ControlPlane --> Runner["runner"]
    ControlPlane --> ScriptManager["script_manager"]
    ControlPlane --> PluginManager["plugin_manager"]

    ApiLayer --> OperationApi["operation api"]
    ApiLayer --> VisionApi["vision api"]
    ApiLayer --> SystemApi["system api"]
    ApiLayer --> ApiCommon["api common models"]

    RuntimeLayer --> AccessibilityRuntime["accessibility runtime"]
    RuntimeLayer --> RootRuntime["root runtime"]
    RuntimeLayer --> VisionRuntime["vision runtime"]
    RuntimeLayer --> ShellRuntime["shell fallback runtime"]
    RuntimeLayer --> RuntimeCommon["shared runtime support"]
```

## Agent Internal Structure

```mermaid
flowchart LR
    subgraph Agent["agent"]
        direction LR

        subgraph ControlPlane["control plane"]
            direction TB
            SessionManager["session_manager"]
            Runner["runner"]
            ScriptManager["script_manager"]
            PluginManager["plugin_manager"]
        end

        subgraph ApiLayer["api layer"]
            direction TB
            OperationApi["operation api"]
            VisionApi["vision api"]
            SystemApi["system api"]
            ApiCommon["api common models"]
        end

        subgraph ApiInternal["api internals"]
            direction TB
            Registry["registry"]
            Router["router"]
            Fallback["fallback chain"]
        end

        subgraph RuntimeLayer["runtime layer"]
            direction TB
            AccessibilityRuntime["accessibility runtime"]
            RootRuntime["root runtime"]
            VisionRuntime["vision runtime"]
            ShellRuntime["shell fallback runtime"]
        end
    end

    SessionManager -->|"server commands / lifecycle coordination"| Runner
    SessionManager -->|"script lifecycle control"| ScriptManager
    SessionManager -->|"plugin lifecycle control"| PluginManager

    Runner -->|"structured api call"| OperationApi
    Runner -->|"structured api call"| VisionApi
    Runner -->|"structured api call"| SystemApi

    ScriptManager -->|"ScriptX-bound calls"| OperationApi
    ScriptManager -->|"ScriptX-bound calls"| VisionApi
    ScriptManager -->|"ScriptX-bound calls"| SystemApi

    PluginManager -->|"api extension"| OperationApi
    PluginManager -->|"api extension"| VisionApi
    PluginManager -->|"runtime/provider extension"| Router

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

## Responsibilities

### `session_manager`

`session_manager` is the control-plane entry point. Its responsibilities are limited to:

- maintaining sessions with `server`
- receiving `server` commands
- delegating structured API calls to `runner`
- notifying `script_manager` and `plugin_manager` about lifecycle changes
- maintaining session state and callback bridges

`session_manager` must not directly execute capabilities.

### `runner`

`runner` is responsible for:

- acting as the unified proxy for server-initiated API calls
- acting as the local debugging and API smoke-test entry point
- normalizing structured API inputs and outputs
- collecting results, errors, and execution metadata

`runner` must not execute scripts. Scripts are executed by `script_manager + ScriptX` and call capabilities through controlled API facades.

### `script_manager`

`script_manager` is responsible for:

- script registration, loading, and unloading
- script runtime context management
- script execution through `ScriptX`
- script lifecycle management:
  - load
  - init
  - run
  - cancel
  - dispose

Scripts may only access capabilities through controlled API facades.

### `plugin_manager`

Plugins are divided into two categories:

- API extension plugins
  - extend `operation`, `vision`, or `system` APIs
  - add helpers, DSLs, or higher-level utilities
- runtime/provider extension plugins
  - register new execution implementations for an existing API capability
  - add analysis engines, OCR providers, detector providers, or native providers

Plugins must not directly override core APIs. They may only register through explicit extension points.

## API As The Capability Center

API is the single center for capability definition, capability organization, and capability input/output contracts.

The three primary API domains are:

- `operation`
- `vision`
- `system`

### `operation` API

Handles interaction and automation actions:

- point input
  - `tap_point`
  - `swipe_path`
  - `long_press`
  - `multi_touch`
- node actions
  - `find_node`
  - `wait_node`
  - `click_node`
  - `scroll_to_node`
- text input
  - `set_text`
  - `clear_text`
  - `append_text`
- app control
  - `launch_app`
  - `stop_app`
  - `foreground_app`
- state query
  - `current_activity`
  - `ui_snapshot`

### `vision` API

Handles visual and image-based automation:

- `capture_frame`
- `capture_region`
- `sample_pixel`
- `sample_region`
- `match_template`
- `run_ocr`
- `run_detector`

### `system` API

Handles device- and system-oriented capabilities:

- `device_info`
- `display_metrics`
- `rotation`
- `package_state`
- `settings`
- `accessibility_state`
- `root_state`

## API Internal Structure

Each API domain may contain three categories of internal support:

- `router`
- `registry`
- `fallback`

These are internal implementation helpers for the API domain. They are not separate capability layers.

### `registry`

The registry is responsible for:

- tracking which providers are available
- tracking which runtimes are healthy
- storing current device capabilities
- storing degraded capability states

### `router`

The router is responsible for:

- choosing the correct implementation for an API action
- deciding when to downgrade
- normalizing results

### `fallback`

The fallback chain defines execution order for each API action. For example:

- `click_node`
  - accessibility semantic click
  - root geometric click
  - shell geometric click
- `capture_frame`
  - root frame source
  - shell screenshot

## Runtime As The Shared Support Layer

`runtime` is the layer for long-lived runtime entities and cross-capability shared support. It does not define outward-facing capabilities.

Suggested structure:

- `runtime/accessibility`
- `runtime/root`
- `runtime/vision`
- `runtime/shell`
- `runtime/common`

### `runtime/accessibility`

Responsible for:

- the Android accessibility service itself
- window-tree caching
- node lookup
- gesture dispatch
- accessibility event streams

### `runtime/root`

Responsible for:

- root availability probing
- privileged command execution
- high-performance input bridges
- enabling accessibility with root
- privileged system operations

### `runtime/vision`

Responsible for:

- frame pipelines
- frame buffers
- ROI extraction
- analysis scheduling
- inference bridges

### `runtime/shell`

Responsible for:

- shell command execution
- shell/adb fallback
- `uiautomator dump` fallback
- screenshot fallback

## Root And Accessibility As The Two Primary Pillars

Normal app automation and game automation require two complementary pillars:

- `accessibility`
  - semantic node access
  - element-level actions
  - page waiting
  - text input
- `root`
  - high-performance input
  - privileged system operations
  - proactive accessibility enablement
  - high-throughput visual capture

Their relationship is:

- accessibility handles understanding the UI and operating on semantic elements
- root handles high-performance input and privileged support
- shell/adb handles final fallback

## Vision Split: Frame Sources And Analysis

Vision must be split into two layers:

- frame sources
- analysis

### Frame Sources

Responsible for obtaining images or frames:

- root frame source
- shell screenshot frame source
- future native high-throughput frame source

### Analysis

Responsible for consuming frames:

- pixel sampling
- color matching
- template matching
- OCR adapters
- detector adapters

The first stage should default to on-demand frame capture. Continuous frame streaming can be added later.

## Shell / ADB Positioning

`shell/adb` is not a primary execution path. It exists for:

- final fallback
- debugging and recovery
- compatibility when a stronger implementation is unavailable

It must not remain the long-term primary implementation.

## `server` And `agent` Boundary

### `server`

Responsible for:

- device discovery
- session management
- command dispatch
- orchestration
- result aggregation
- cluster control

### `agent`

Responsible for:

- device-side capability execution
- provider routing and fallback
- visual capture and analysis
- script execution
- plugin extension

`server` must not implement high-throughput visual processing or low-level input execution.

## Suggested Package Structure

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

## Architectural Constraints

- `api` is the single center for capability organization
- `runtime` only carries runtime entities and shared support, not outward-facing capability definitions
- `session_manager` must not directly execute capabilities
- `runner` must not execute scripts
- scripts may only access controlled API facades
- plugins may only extend through explicit extension points
- every API must define explicit routing and fallback rules
- privileged capabilities must be exposed only indirectly through APIs
- protocol models, internal API models, and script models must remain separate

## Relationship To The Development Plan

This document defines the stable architecture boundary. Phases, sequencing, acceptance criteria, and deferred items belong in:

- `docs/development-plan.md`
- `docs/development-plan.zh-CN.md`
