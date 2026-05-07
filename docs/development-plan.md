# AutoDroidX Development Plan

## Overview

This document defines the execution order, stage goals, and acceptance criteria for AutoDroidX.

Architecture boundaries, module responsibilities, and package layout are no longer carried by this document. Those are defined in:

- `docs/architecture.zh-CN.md`
- `docs/architecture.md`
- `docs/development-guidelines.zh-CN.md`
- `docs/development-guidelines.md`

## Current Phase Assessment

Based on the current codebase state:

- Phase 1: completed
- Phase 2: completed
- Phase 3: in progress
- Phase 4 and beyond: not started

Notes:

- the project already has single-device startup, host-device sessions, structured command execution, basic input, app control, screenshots, UI dump, and some higher-level UI-dump-based capabilities
- however, the device side has not yet been fully migrated to the formal architecture centered on `api`, supported by `runtime`, driven by `root` and `accessibility`, and extended by a first-class vision domain

## Execution Goals

- evolve the current prototype into a stable Android automation execution platform
- use `agent` as the device-side execution core
- use `server` as the control plane, orchestration plane, and cluster plane
- support both normal app scenarios and game-oriented scenarios under one capability model
- support low-privilege, high-privilege, and final-fallback execution paths in one architecture

## Phases

The project is delivered in seven phases:

1. Foundation and runtime bootstrap
2. Host-device communication and control plane
3. Agent architecture convergence and capability-center refactor
4. Root and Accessibility as the two primary execution pillars
5. Vision foundations and analysis interfaces
6. Script runtime and plugin system
7. Multi-device orchestration, testing, and delivery

## Phase 1: Foundation And Runtime Bootstrap

### Objective

Establish a stable, observable, diagnosable single-device startup loop.

### Current Status

Completed.

### Delivered

- device-side `agent` startup path
- structured bootstrap logging
- runtime metadata reporting
- baseline error model

### Acceptance Criteria

- a single device can start the agent reliably
- startup outcome is deterministically observable
- initialization failures are visible through logs and exit status

## Phase 2: Host-Device Communication And Control Plane

### Objective

Create the first formal `server -> agent` control loop.

### Current Status

Completed.

### Delivered

- initial `server` module
- socket-based host-device control path
- session establishment and timeout handling
- structured request-response protocol

### Acceptance Criteria

- `server` can start the agent and establish a session
- the host can send structured commands and receive structured responses
- disconnects and timeouts are handled explicitly

## Phase 3: Agent Architecture Convergence And Capability-Center Refactor

### Objective

Refactor the current command-driven implementation into the formal architecture centered on `api` and supported by `runtime`.

### Scope

- formalize the control-plane roles of:
  - `session_manager`
  - `runner`
  - `script_manager`
  - `plugin_manager`
- define `api` as the capability center with:
  - `operation`
  - `vision`
  - `system`
- move shared low-level logic into `runtime`
- establish internal API support layers:
  - registry
  - router
  - fallback
- migrate existing capabilities into the new structure instead of continuing to extend the old command layer

### Deliverables

- independent architecture documents
- independent development-guideline documents
- new package skeleton
- first migrated API domains

### Acceptance Criteria

- every new capability must be assigned to an API domain first
- shared execution logic is no longer duplicated across capability directories
- `session_manager` does not execute capabilities directly
- `runner` only acts as the structured API proxy and local debugging entry point

## Phase 4: Root And Accessibility As The Two Primary Execution Pillars

### Objective

Establish the formal execution backbone for normal app scenarios and privileged scenarios.

### Scope

- implement `runtime/accessibility`
- implement `runtime/root`
- define the cooperation state machine between root and accessibility
- support proactive accessibility enablement through root
- move `operation` APIs away from shell-first execution toward:
  - accessibility
  - root
  - shell/adb fallback

### Deliverables

- formal accessibility runtime
- formal root runtime
- API-level provider routing and fallback chains

### Acceptance Criteria

- element-oriented app automation uses accessibility as the primary path
- high-performance privileged input uses root as the primary path
- shell/adb remains a working fallback when stronger paths are unavailable

## Phase 5: Vision Foundations And Analysis Interfaces

### Objective

Build the visual foundation for game automation and future inference-heavy capabilities.

### Scope

- split vision into:
  - frame sources
  - analysis
- establish the on-demand frame capture path
- implement:
  - `capture_frame`
  - `capture_region`
  - `sample_pixel`
  - `sample_region`
- define stable interfaces for OCR and detector integration

### Deliverables

- initial `vision` API domain
- initial `runtime/vision`
- unified frame and region models

### Acceptance Criteria

- the device side can perform structured frame capture
- analysis paths consume unified frame models
- visual execution is no longer hard-bound to one screenshot implementation

## Phase 6: Script Runtime And Plugin System

### Objective

Introduce dynamic execution and extensibility without breaking architecture boundaries.

### Scope

- run scripts through `ScriptX + Lua backend`
- establish a script execution model based on `Kotlin control plane + native Lua host + controlled API facades`
- add formal script lifecycle commands:
  - `script_load`
  - `script_start`
  - `script_cancel`
  - `script_dispose`
- export the script-visible capability surface through `ApiRegistry`
- deliver the first script-facing domains:
  - `adx.operation`
  - `adx.vision`
  - `adx.system`
- establish the plugin system:
  - API extension
  - runtime/provider extension
- manage script and plugin lifecycles

### Deliverables

- formal `script_manager` runtime
- `ScriptEngineBridge` JNI layer and native Lua host
- Lua sample scripts and controlled facade adapters
- plugin registration and lifecycle system
- sample scripts and sample plugins

### Acceptance Criteria

- Lua scripts can call controlled APIs
- script lifecycle is controlled through formal commands instead of only manual state mutation
- ScriptX backend details remain isolated inside the native bridge
- plugins can register through explicit extension points
- scripts and plugins cannot bypass APIs and access low-level internals directly

## Phase 7: Multi-Device Orchestration, Testing, And Delivery

### Objective

Upgrade the project into a sustainable automation platform.

### Scope

- multi-device session management
- task isolation and scheduling
- explicit test layering:
  - unit tests
  - integration tests
  - device smoke tests
- build, documentation, and delivery convergence

### Deliverables

- multi-device orchestration support
- complete test layering
- stable delivery pipeline

### Acceptance Criteria

- multi-device tasks do not interfere with each other
- local testing and device testing are clearly separated
- architecture docs, development guidelines, and development plans remain synchronized
