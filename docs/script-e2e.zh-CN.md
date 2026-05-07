# AutoDroidX Lua 脚本端到端联调

本文档给出当前一稿 Lua 脚本联调的最小闭环。

## 前提

- 已连接 Android 设备
- `agent` 可正常启动
- `server` 可正常通过 adb 与设备通信
- 本地已有 Lua 脚本

示例脚本可直接使用：

- `docs/examples/lua/basic-script.lua`

## 核心约束

`script_register --entry-path` 需要的是设备侧绝对路径，不是本地路径。

为避免手工执行 `adb push`，当前 `server` 已提供：

- `script_upload`

它负责把本地 Lua 文件或脚本目录推到设备，并返回设备侧 `remoteEntryPath`。

## 场景一：上传单个 Lua 文件

```bash
./gradlew :server:run --args='script_upload --serial <device-serial> --local-path /abs/path/to/basic-script.lua'
```

典型输出：

```text
script_upload:
  serial=<device-serial>
  localPath=/abs/path/to/basic-script.lua
  remoteDir=/data/local/tmp/autodroidx/scripts
  remotePath=/data/local/tmp/autodroidx/scripts/basic-script.lua
  remoteEntryPath=/data/local/tmp/autodroidx/scripts/basic-script.lua
  pushedType=file
```

随后注册脚本：

```bash
./gradlew :server:run --args='script_register --serial <device-serial> --id basic-demo --entry-path /data/local/tmp/autodroidx/scripts/basic-script.lua --engine scriptx-lua'
```

加载并启动：

```bash
./gradlew :server:run --args='script_load --serial <device-serial> --id basic-demo'
./gradlew :server:run --args='script_start --serial <device-serial> --id basic-demo'
```

查询状态：

```bash
./gradlew :server:run --args='script_status --serial <device-serial> --id basic-demo'
./gradlew :server:run --args='script_list --serial <device-serial>'
```

取消与释放：

```bash
./gradlew :server:run --args='script_cancel --serial <device-serial> --id basic-demo'
./gradlew :server:run --args='script_dispose --serial <device-serial> --id basic-demo'
```

## 场景二：上传脚本目录

当脚本目录中存在多个 Lua 文件，且入口脚本会 `require(...)` 同目录模块时，建议直接上传整个目录。

例如本地目录结构：

```text
/abs/path/to/demo/
  main.lua
  util.lua
  flow/
    bootstrap.lua
```

上传目录时必须显式指定入口相对路径：

```bash
./gradlew :server:run --args='script_upload --serial <device-serial> --local-path /abs/path/to/demo --entry-relative main.lua'
```

若入口在子目录中：

```bash
./gradlew :server:run --args='script_upload --serial <device-serial> --local-path /abs/path/to/demo --entry-relative flow/bootstrap.lua'
```

典型输出中的 `remoteEntryPath` 可直接用于 `script_register --entry-path`。

## 自定义远端目录

默认远端目录为：

- `/data/local/tmp/autodroidx/scripts`

如需隔离不同实验批次，可显式指定：

```bash
./gradlew :server:run --args='script_upload --serial <device-serial> --local-path /abs/path/to/basic-script.lua --remote-dir /data/local/tmp/autodroidx/scripts/dev'
```

## 推荐联调顺序

1. `script_upload`
2. `script_register`
3. `script_load`
4. `script_start`
5. `script_status`

若脚本已稳定，也可以在 `script_register` 时配合 `--enabled true` 让它自动进入后续流程，但当前更推荐显式执行 `load/start`，便于定位问题。

## 当前行为说明

- `script_cancel` 是协作式取消，不是强杀
- 运行中脚本需要在宿主调用点、`sleep()` 或主动检查取消状态时收敛
- `adx.script.exit(detail)` 会让脚本以 `COMPLETED` 结束
- `adx.script.cancel(detail)` 会让脚本以 `CANCELLED` 结束
- `adx.script.on_dispose(fn)` 中注册的回调会在运行结束阶段执行
