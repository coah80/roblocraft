local started = os.clock()

local ok, message = pcall(function()
	local n = 0
	while true do
		n += 1
	end
end)

print(`Runaway loop stopped after {string.format("%.1f", os.clock() - started)}s: {ok} {message}`)

task.wait(1)
print("TimeoutDemo is still alive after the timeout")
