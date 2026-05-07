local CONFIG = {
  rounds = 10,
  targetHex = "#FF4DDB",
  tolerance = 18,
  prepareTimeoutMs = 5000,
  roundReadyTimeoutMs = 6000,
  waitPixelTimeoutMs = 5000,
  roundCompleteTimeoutMs = 4000,
  pollIntervalMs = 20,
  tapProvider = nil,
  waitStrategy = "full_frame",
  activityName = ".runtime.benchmark.BenchmarkColorReactionActivity",
}

local function now_ms()
  return adx.script.now_ms()
end

local function log(message)
  adx.script.log("info", message)
end

local function ensure_not_cancelled(stage)
  if adx.script.is_cancelled() then
    adx.script.cancel("cancelled at " .. stage)
  end
end

local function average(values)
  if #values == 0 then
    return -1
  end
  local sum = 0
  for _, value in ipairs(values) do
    sum = sum + value
  end
  return sum / #values
end

local function wait_snapshot(run_token, timeout_ms, label, predicate)
  local deadline = now_ms() + timeout_ms
  while now_ms() <= deadline do
    ensure_not_cancelled(label)
    local snapshot = adx.system.benchmark_color_reaction_snapshot({
      runToken = run_token
    })
    if snapshot.runToken ~= nil and predicate(snapshot) then
      return snapshot
    end
    adx.script.sleep(CONFIG.pollIntervalMs)
  end
  error("timeout waiting snapshot: " .. label)
end

local function format_number(value)
  if value == nil then
    return "nil"
  end
  return string.format("%.2f", value)
end

function main()
  local prepared = adx.system.prepare_benchmark_color_reaction({
    rounds = CONFIG.rounds,
    targetHex = CONFIG.targetHex
  })

  log("benchmark prepared runToken=" .. prepared.runToken .. " applicationId=" .. prepared.applicationId)

  adx.operation.launch_app({
    packageName = prepared.applicationId,
    activityName = CONFIG.activityName
  })

  local ready_snapshot = wait_snapshot(
    prepared.runToken,
    CONFIG.prepareTimeoutMs,
    "activity_ready",
    function(snapshot)
      return snapshot.activityReady == true and snapshot.blockCenterX >= 0 and snapshot.blockCenterY >= 0
    end
  )

  local tap_x = ready_snapshot.blockCenterX
  local tap_y = ready_snapshot.blockCenterY
  log("benchmark activity ready center=(" .. tap_x .. "," .. tap_y .. ")")

  local observation_latencies = {}
  local dispatch_latencies = {}
  local completion_latencies = {}
  local end_to_end_latencies = {}

  for round = 1, CONFIG.rounds do
    local cycle_snapshot = wait_snapshot(
      prepared.runToken,
      CONFIG.roundReadyTimeoutMs,
      "cycle_ready_" .. round,
      function(snapshot)
        return snapshot.completedRounds == (round - 1) and snapshot.cycleId >= round and snapshot.activityReady == true
      end
    )

    local wait_result = adx.vision.wait_pixel({
      targetHex = CONFIG.targetHex,
      tolerance = CONFIG.tolerance,
      x = tap_x,
      y = tap_y,
      timeoutMs = CONFIG.waitPixelTimeoutMs,
      pollMs = 1,
      strategy = CONFIG.waitStrategy
    })

    if wait_result.matched ~= true then
      error("wait_pixel did not match on round " .. round)
    end

    local detected_at_ms = now_ms()
    local tap_result = adx.operation.input_tap({
      x = tap_x,
      y = tap_y,
      provider = CONFIG.tapProvider
    })
    local dispatched_at_ms = now_ms()

    local completed_snapshot = wait_snapshot(
      prepared.runToken,
      CONFIG.roundCompleteTimeoutMs,
      "round_complete_" .. round,
      function(snapshot)
        return snapshot.completedRounds >= round and snapshot.lastCompletedCycleId >= round
      end
    )

    if completed_snapshot.lastTapAccepted ~= true then
      error("benchmark tap rejected on round " .. round .. " reason=" .. tostring(completed_snapshot.lastTapReason))
    end

    local target_visible_at_ms = completed_snapshot.lastCompletedVisibleAtMs
    local clicked_at_ms = completed_snapshot.lastCompletedClickedAtMs
    local observation_latency_ms = math.max(0, detected_at_ms - target_visible_at_ms)
    local dispatch_latency_ms = math.max(0, dispatched_at_ms - detected_at_ms)
    local completion_latency_ms = math.max(0, clicked_at_ms - dispatched_at_ms)
    local end_to_end_latency_ms = math.max(0, clicked_at_ms - target_visible_at_ms)

    table.insert(observation_latencies, observation_latency_ms)
    table.insert(dispatch_latencies, dispatch_latency_ms)
    table.insert(completion_latencies, completion_latency_ms)
    table.insert(end_to_end_latencies, end_to_end_latency_ms)

    log(
      "round=" .. round ..
      " cycle=" .. completed_snapshot.lastCompletedCycleId ..
      " source=" .. tostring(wait_result.frameSourceType) ..
      " tapProvider=" .. tostring(tap_result.provider) ..
      " observationMs=" .. observation_latency_ms ..
      " dispatchMs=" .. dispatch_latency_ms ..
      " completionMs=" .. completion_latency_ms ..
      " totalMs=" .. end_to_end_latency_ms ..
      " snapshotLatencyMs=" .. completed_snapshot.lastLatencyMs
    )
  end

  local summary =
    "lua_benchmark_color_reaction " ..
    "rounds=" .. CONFIG.rounds ..
    " avgObservationMs=" .. format_number(average(observation_latencies)) ..
    " avgDispatchMs=" .. format_number(average(dispatch_latencies)) ..
    " avgCompletionMs=" .. format_number(average(completion_latencies)) ..
    " avgTotalMs=" .. format_number(average(end_to_end_latencies))

  log(summary)
  adx.script.exit(summary)
end
