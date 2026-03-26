# AutoDroidX Development Plan

## Overview

This document defines the execution plan for building AutoDroidX from its current prototype state into a usable Android automation platform.

At the moment, the repository only contains:

- A device-side `agent` Android module
- A minimal JNI bridge prototype
- A draft architecture in the README

The following major parts are not implemented yet:

- Host-side `server`
- Structured communication protocol
- Real automation capability layer
- Script runtime integration based on `ScriptX`
- Multi-device management

The plan below is organized to first establish a stable single-device execution loop, then add protocol, automation capability, script runtime, and finally platform-level orchestration.

## Goals

- Build a low-intrusive Android automation toolkit with a device-side agent as the execution core
- Provide a host-side server for device discovery, agent lifecycle management, and task dispatch
- Expose Android automation capabilities through a stable runtime API
- Support script-based automation through a native script loader
- Scale from single-device execution to multi-device centralized management

## Current State

### Implemented

- Android `agent` module with `app_process` entrypoint
- Manual deployment and startup through `adb`
- JNI bootstrap path between Kotlin and C++
- Jenny-based native proxy generation for Kotlin-to-native interoperability
- Basic logging and argument parsing

### Missing

- `server` module and host control plane
- Transport and command protocol
- Automation primitives such as input injection and app control
- Script runtime integration
- Session model, task model, and device registry
- Test strategy beyond sample placeholders

## Architecture Delivery Strategy

The project should be delivered in six phases:

1. Foundation and runtime bootstrap
2. Host-device communication and control plane
3. Core Android automation capabilities
4. Script runtime and host API exposure
5. Multi-device orchestration
6. Stability, testing, and delivery readiness

Each phase must produce a usable increment and define a concrete acceptance gate before the next phase begins.

## Phase 1: Foundation And Runtime Bootstrap

### Objective

Turn the current prototype into a stable, observable, single-device execution runtime.

### Scope

- Formalize module responsibilities for `agent`, `server`, and `script-loader`
- Refactor the current `Main` bootstrap into a structured startup sequence
- Add device-side lifecycle states:
  - startup
  - initialization
  - ready
  - failure
  - shutdown
- Normalize logging across Kotlin and native code
- Add build metadata reporting:
  - agent version
  - ABI
  - Android version
  - supported capabilities
- Define a device-side error model and exit codes

### Deliverables

- Stable `agent` startup path
- Standardized runtime state reporting
- Structured bootstrap logs
- Documented startup flow

### Acceptance Criteria

- A single Android device can start the agent reliably via `adb`
- Agent startup returns deterministic success or failure state
- Crash and initialization failures are visible through logs and exit status

## Phase 2: Host-Device Communication And Control Plane

### Objective

Create the first real control loop between host and device.

### Scope

- Introduce a new host-side `server` module
- Design a minimal protocol for:
  - handshake
  - heartbeat
  - command request
  - command response
  - error response
- Choose and implement an initial transport mechanism
  - Recommended first option: socket transport via `adb forward` or `adb reverse`
- Add protocol versioning
- Implement basic device connection management on the host
- Support single-device session establishment and teardown

### Deliverables

- `server` bootstrap and device connection manager
- Initial host-device protocol document
- First command execution loop
- Session and timeout handling

### Acceptance Criteria

- The host can start the agent and establish a session
- The host can send a structured command and receive a structured response
- Timeouts and disconnects are handled explicitly

## Phase 3: Core Android Automation Capabilities

### Objective

Turn the agent into a usable Android automation execution engine.

### Scope

- Implement input primitives:
  - tap
  - swipe
  - key event
  - text input
- Implement application control:
  - launch app
  - stop app
  - query foreground app
- Implement device context queries:
  - display metrics
  - rotation
  - package state
- Select and implement an initial UI inspection path
  - Accessibility
  - UiAutomator
  - shell-based fallback
- Define the automation capability API surface exposed by the agent

### Deliverables

- Capability service layer inside `agent`
- Command-to-capability execution mapping
- Error reporting for unsupported or failed operations
- A staged visual capability plan:
  - short term: shell-based screenshot and UI dump for debugging and validation
  - later agent-focused phase: high-frequency frame acquisition, pixel sampling, and device-side image analysis

### Acceptance Criteria

- A host can run a minimal automation flow end-to-end
- Example flow:
  - launch target app
  - wait for readiness
  - click a coordinate or element
  - input text
  - verify app state change

### Deferred Work Note

High-throughput vision work is intentionally deferred until the agent execution layer is further stabilized. The current plan is:

- keep `server` focused on operator management, orchestration, and cluster control
- keep early vision support limited to debug-grade screenshot and UI dump flows
- design high-frame-rate capture, pixel sampling, and image analysis as a later agent-side capability track once real script workloads define the exact performance requirements

## Phase 4: Script Runtime And Host API Exposure

### Objective

Load and execute user automation logic dynamically instead of hardcoding all behavior in Kotlin.

### Scope

- Replace the current JNI demo with a real `script-loader`
- Integrate `ScriptX`
- Define a script host API that exposes:
  - logging
  - timing
  - device input
  - app lifecycle
  - state query
- Add script lifecycle management:
  - load
  - init
  - execute
  - timeout
  - cancel
  - dispose
- Define runtime isolation and exception handling behavior

### Deliverables

- Working script runtime integration
- Stable host API contract for scripts
- Sample script and script execution path

### Acceptance Criteria

- The host can submit a script payload
- The device can load and execute the script
- Script result, logs, and failures are returned in structured form

## Phase 5: Multi-Device Orchestration

### Objective

Upgrade from a single-device tool into a multi-device automation platform.

### Scope

- Add a host-side device registry
- Support concurrent sessions across multiple devices
- Add task routing and task isolation
- Track device metadata and health state
- Track per-session logs and execution history

### Deliverables

- Multi-device session manager
- Device state model
- Concurrent task execution support

### Acceptance Criteria

- The server can manage multiple attached devices
- Different tasks can run on different devices without state interference
- Device connection loss does not corrupt unrelated sessions

## Phase 6: Stability, Testing, And Delivery Readiness

### Objective

Make the system maintainable, testable, and ready for continuous development.

### Scope

- Define test layers:
  - unit tests
  - protocol tests
  - integration tests
  - device smoke tests
- Improve crash recovery and restart behavior
- Remove temporary build workflow shortcuts where possible
- Standardize generated-code handling
- Expand architecture and developer documentation
- Prepare contributor workflow for new modules

### Deliverables

- Test plan and baseline test suite
- Recovery and retry strategy
- Cleaned build and generation flow
- Developer onboarding documentation

### Acceptance Criteria

- A new developer can build the project and run the minimal flow from documentation
- Core single-device flow is covered by automated validation
- Regressions in protocol or startup are caught before release

## Milestones

### M1: Single-Device Runtime Ready

- Agent startup is stable
- Runtime lifecycle is defined
- Host can deploy and launch agent predictably

### M2: Host-Device Session Established

- `server` exists
- Host-device session can be created
- Structured commands and responses work

### M3: Minimum Automation Capability Available

- Input and app control commands are available
- A minimal Android automation scenario runs end-to-end

### M4: Script Execution Enabled

- `ScriptX` is integrated
- Scripts can call host APIs
- Script execution results are observable and controllable

### M5: Multi-Device Management Available

- Multiple devices can be registered and controlled
- Sessions and tasks are isolated

### M6: Developer-Usable Platform

- Tests, docs, and recovery paths are in place
- The project is usable for iterative feature development

## Recommended Near-Term Execution Order

The immediate implementation order should be:

1. Harden the device-side `agent` bootstrap and runtime states
2. Create the `server` module and session protocol
3. Implement the first structured host-to-device command
4. Add minimum automation primitives
5. Integrate the script runtime after the capability API becomes stable

This order avoids building script execution on top of an unstable transport or undefined device API.

## Immediate Backlog

### Priority 0

- Create `server` module scaffold
- Define protocol schema and transport direction
- Refactor `agent` bootstrap into explicit startup stages
- Introduce runtime status reporting object

### Priority 1

- Implement session handshake
- Implement heartbeat and disconnect handling
- Add one command path for a device info query
- Add one command path for a simple input operation

### Priority 2

- Implement app launch and app stop
- Define capability registry
- Replace JNI hello-world path with script-loader bootstrap skeleton

## Risks

- `app_process`-based startup is practical but sensitive to packaging and library loading details
- Native and Kotlin interoperability will become harder to maintain if the boundary is not formalized early
- Building the script layer before the capability layer is stable will create repeated API churn
- Multi-device support will increase complexity quickly if session and protocol models are not defined first

## Decisions To Lock Early

The following technical decisions should be confirmed as early as possible:

- Host implementation language for `server`
- Transport choice for host-device communication
- Serialization format for protocol messages
- Primary Android automation backend
- Script packaging and distribution model
- Session identity and task identity model

## Success Definition

AutoDroidX should be considered minimally successful when all of the following are true:

- A host machine can discover a device, start the agent, and establish a session
- The host can send structured automation commands to the device
- The device can execute commands and report structured results
- A script can be loaded and call exposed automation APIs
- The same host can manage more than one device without cross-session interference
