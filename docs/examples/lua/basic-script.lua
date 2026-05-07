local script_id = adx.script.id()
adx.script.log("info", "script starting: " .. script_id)

local metadata = adx.script.metadata()
adx.script.log("info", "entry=" .. metadata.entryPath)

local state = adx.script.state()
adx.script.log("info", "initial_state=" .. state.state)

adx.script.on_dispose(function()
  adx.script.log("info", "dispose hook executed: " .. script_id)
end)

local health = adx.system.health({ port = 0 })
adx.script.log("info", "health provider=" .. health.provider)

local app = adx.system.foreground_app()
if app.packageName ~= nil then
  adx.script.log("info", "foreground package=" .. app.packageName)
end

adx.operation.launch_app({
  packageName = "com.android.settings"
})

adx.script.sleep(300)

if adx.script.is_cancelled() then
  adx.script.cancel("cancelled after launch_app")
end

adx.script.exit("basic-script completed")
