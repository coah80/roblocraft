local Players = game:GetService("Players")
local PartFactory = require(script.Parent.PartFactory)

local commands = {}

function commands.speed(player, amount)
	local humanoid = player.Character and player.Character:FindFirstChildOfClass("Humanoid")
	if humanoid then
		humanoid.WalkSpeed = tonumber(amount) or 16
		return `WalkSpeed set to {humanoid.WalkSpeed}`
	end
	return "no character"
end

function commands.jump(player, power)
	local humanoid = player.Character and player.Character:FindFirstChildOfClass("Humanoid")
	if humanoid then
		humanoid.JumpPower = tonumber(power) or 50
		return `JumpPower set to {humanoid.JumpPower}`
	end
	return "no character"
end

function commands.part(player)
	local root = player.Character and player.Character:FindFirstChild("HumanoidRootPart")
	if not root then
		return "no character"
	end
	PartFactory.make({
		Name = player.Name .. "Part",
		Size = Vector3.new(2, 2, 2),
		Position = root.Position + root.CFrame.LookVector * 6 + Vector3.new(0, 4, 0),
		BrickColor = BrickColor.random(),
	})
	return "spawned a part"
end

function commands.heal(player)
	local humanoid = player.Character and player.Character:FindFirstChildOfClass("Humanoid")
	if humanoid then
		humanoid.Health = humanoid.MaxHealth
		return "healed"
	end
	return "no character"
end

local function onPlayerAdded(player)
	player.Chatted:Connect(function(message)
		local name, argument = string.match(message, "^!(%a+)%s*(.*)$")
		local command = name and commands[string.lower(name)]
		if command then
			local ok, result = pcall(command, player, argument)
			print(`[{player.Name}] !{name}: {ok and result or "error: " .. tostring(result)}`)
		end
	end)
end

Players.PlayerAdded:Connect(onPlayerAdded)
for _, player in Players:GetPlayers() do
	onPlayerAdded(player)
end
