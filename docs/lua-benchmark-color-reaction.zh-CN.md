# Lua 找色点击基准测试

本文档说明如何运行 Lua 版找色点击基准测试脚本。

脚本文件：

- `docs/examples/lua/benchmark-color-reaction.lua`

## 目标

这份脚本不是替代现有 Kotlin `BenchmarkColorReactionRunner`，而是用于验证脚本层首版能力是否已经足够支撑一个真实的自动化基准流程。

它会直接通过脚本 facade 调用：

- `adx.system.prepare_benchmark_color_reaction`
- `adx.system.benchmark_color_reaction_snapshot`
- `adx.operation.launch_app`
- `adx.operation.input_tap`
- `adx.vision.wait_pixel`
- `adx.script.now_ms`
- `adx.script.sleep`
- `adx.script.log`
- `adx.script.exit`

## 脚本做了什么

1. 初始化 benchmark run token
2. 启动 benchmark activity
3. 通过 benchmark snapshot 等待 activity ready
4. 读取 block 中心坐标
5. 每轮等待目标颜色出现
6. 命中后立即点击
7. 再通过 snapshot 等待该轮完成
8. 汇总脚本视角的延迟指标

## 输出指标

当前脚本会记录并输出：

- `observationMs`
  - 脚本检测到目标颜色的延迟
- `dispatchMs`
  - 脚本从检测到颜色到提交点击的延迟
- `completionMs`
  - 点击提交到 benchmark activity 完成记录的延迟
- `totalMs`
  - 从目标出现到点击完成的总延迟
- `snapshotLatencyMs`
  - benchmark activity 自身记录的上一轮延迟

## 运行方式

先把脚本上传到设备：

```bash
./gradlew :server:run --args='script_upload --serial <device-serial> --local-path /abs/path/to/AutoDroidX/docs/examples/lua/benchmark-color-reaction.lua'
```

命令返回结果里的 `remoteEntryPath` 就是后续注册时应使用的设备侧入口路径。

注册脚本：

```bash
./gradlew :server:run --args='script_register --serial <device-serial> --id lua-benchmark-color --entry-path <remoteEntryPath> --engine scriptx-lua'
```

启动脚本：

```bash
./gradlew :server:run --args='script_load --serial <device-serial> --id lua-benchmark-color'
./gradlew :server:run --args='script_start --serial <device-serial> --id lua-benchmark-color'
```

查看状态：

```bash
./gradlew :server:run --args='script_status --serial <device-serial> --id lua-benchmark-color'
```

## 当前定位

这份脚本当前主要用于回答两个问题：

- 脚本层是否已经能编排真实的视觉等待 + 点击闭环
- 脚本层的额外调度开销大概处于什么量级

它现在仍然是“能力验证脚本”，不是最终版 benchmark runner。

## 与 Kotlin benchmark 的区别

Lua 版当前没有复刻 Kotlin runner 的全部优化与校准逻辑，例如：

- 没有 ROI / atomic / stream 的自动策略编排
- 没有单帧抓取耗时校准
- 没有 bridge 帧间隔统计
- 没有 markdown / html 报告输出

但它已经足够验证：

- 脚本生命周期
- 受控 facade
- 动态 API 导出
- ScriptX + Lua 宿主调用链
