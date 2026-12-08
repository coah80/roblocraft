local RunService = game:GetService("RunService")
local Players = game:GetService("Players")

print("ConsoleDemo started; press F9 and open Server Log")
warn("This warning shows in orange")

Players.PlayerAdded:Connect(function(player)
	print(player.Name .. " joined; the Server Scripts tab lists this script")
end)

local ticks = 0
RunService.Heartbeat:Connect(function()
	ticks += 1
	if ticks % 100 == 0 then
		print("heartbeat " .. ticks)
	end
end)

task.delay(5, function()
	error("A deliberate error with a stack trace")
end)
