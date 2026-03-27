# AutoDroidX Development Guidelines

## Purpose

This document constrains future implementation work so the project does not drift away from its architecture and does not accumulate shortcut-driven technical debt.

This document is a hard constraint, not a suggestion list.

## General Rules

- treat `docs/architecture.zh-CN.md` and `docs/architecture.md` as the highest architectural authority
- use `api` as the single center for capability definition and capability organization
- use `runtime` as the layer for long-lived entities and shared execution support
- every new capability must first be assigned to an API domain before any implementation starts
- do not bypass routing and fallback rules for short-term delivery

## Package And Boundary Rules

### `api`

`api` is only responsible for:

- capability definition
- input/output models
- routing
- fallback rules
- result normalization

`api` must not:

- hold long-lived system state
- manage Android service lifecycles
- directly expose transport/protocol models

### `runtime`

`runtime` is only responsible for:

- long-lived runtime entities
- shared support reused by multiple APIs
- Android system bridges
- shared execution support for root, accessibility, vision, and shell

`runtime` must not:

- define outward-facing capabilities
- introduce its own business semantics
- expose direct callable capability entry points to scripts or plugins

### `session`

`session_manager` only handles:

- communication with `server`
- command reception
- lifecycle coordination
- forwarding active API calls to `runner`

`session_manager` must not:

- directly invoke low-level implementations
- assemble fallback chains internally
- couple itself to script execution

### `runner`

`runner` only handles:

- structured API-call proxying
- the unified execution entry for server-initiated calls
- local debugging and API test tooling

`runner` must not:

- execute scripts
- own provider state
- own long-lived system resources

### `script`

The script system must ensure:

- scripts only call capabilities through controlled API facades
- scripts cannot directly access `runtime`
- scripts cannot directly access root shells or shell executors
- script models do not leak into protocol models or internal API models

### `plugin`

Plugins must be explicitly split into:

- API extension plugins
- runtime/provider extension plugins

Plugins must not:

- override core APIs directly
- access non-public internals
- register providers without declared capability metadata

## Capability Implementation Rules

### API First

Before implementing a new capability, the following must be defined:

1. whether it belongs to `operation`, `vision`, or `system`
2. what its outward API contract is
3. what its input/output models are
4. what its default routing order is
5. what its fallback conditions are

No implementation should start before these are clear.

### Fallback Chains Must Be Explicit

Every API capability must explicitly define:

- the primary provider
- the downgrade providers
- the final fallback provider
- the error code used when unavailable

There must be no “temporary for now, unify later” behavior.

### Shared Logic Must Move Into `runtime`

The following categories of repeated logic must not be copied across API capability directories:

- root availability probing
- root command execution
- shell command execution
- accessibility node lookup
- window-tree caching
- frame buffering and ROI extraction

These belong in `runtime` as shared support.

### Shell / ADB Must Remain Fallback Paths

Unless explicitly documented as a short-term compatibility path:

- shell/adb must not become a new primary implementation
- shell/adb must not be used to avoid proper on-agent capability design

If a capability currently exists only through shell/adb, it must be documented in code and docs as:

- fallback only
or
- temporary compatibility path

## Root And Accessibility Collaboration Rules

- `root` and `accessibility` are the two primary capability pillars
- `root` handles high-performance input, privileged actions, and accessibility enablement support
- `accessibility` handles semantic UI queries, node actions, and page observation
- `shell/adb` remains the final fallback

New features must not implement only a root path without considering the accessibility integration point.

## Vision Rules

- vision must always be split into frame sources and analysis
- OCR, YOLO, pixel sampling, and screenshot logic must not be mixed into one class
- the first stage should default to on-demand frame capture
- future continuous frame streaming must build on a clear frame lifecycle model

## Model Boundary Rules

The following model layers must remain separate:

- protocol models
- internal API models
- script models
- plugin metadata models

Protocol models must not be reused as internal API models just for convenience.

## Error And Result Rules

All outward-facing APIs must return unified structured results containing:

- success or failure
- provider information
- downgrade information
- relevant execution metadata

Temporary loosely structured maps or ad hoc strings are not acceptable final outputs.

## Logging And Metrics Rules

- routing decisions must be logged in structured form
- every provider downgrade must record the reason
- critical capabilities must record timing metrics
- shared runtime support must expose unified logging and metrics entry points

## Temporary Implementation Rules

Temporary implementations are allowed only if they also include:

- their scope
- their fallback status
- their intended replacement target
- their exit condition

Anonymous “good enough for now” implementation shortcuts are not allowed.

## Review Checklist

Every new capability or major refactor must be checked against:

1. whether the API domain is explicit
2. whether routing and fallback are defined
3. whether shared logic was incorrectly kept inside a single capability directory
4. whether scripts or plugins can bypass controlled API facades
5. whether protocol models polluted internal implementation
6. whether a new hardcoded primary path was introduced
7. whether provider downgrade reasons are logged

## Documentation Sync Rules

The following changes require synchronized documentation updates:

- adding a new top-level API domain
- adding a new runtime support module
- changing the provider priority order
- introducing a new privileged capability
- introducing a new vision analysis type
- changing script or plugin boundaries

The affected docs include:

- `docs/architecture.zh-CN.md`
- `docs/architecture.md`
- `docs/development-plan.zh-CN.md`
- `docs/development-plan.md`
