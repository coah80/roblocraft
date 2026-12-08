local Players = game:GetService("Players")

local function describe(character)
	local humanoid = character:WaitForChild("Humanoid")
	local health = character:FindFirstChild("Health")
	local animate = character:FindFirstChild("Animate")
	print(character.Name, humanoid.MaxHealth, health and health.ClassName or "none", animate and animate.ClassName or "none")
	humanoid.HealthChanged:Connect(function(value)
		print("health", value)
	end)
end

Players.PlayerAdded:Connect(function(player)
	if player.Character then describe(player.Character) end
	player.CharacterAdded:Connect(describe)
end)

for _, player in ipairs(Players:GetPlayers()) do
	if player.Character then describe(player.Character) end
	player.CharacterAdded:Connect(describe)
end
