local Players = game:GetService("Players")
local PartFactory = require(script.Parent.PartFactory)

local origin = PartFactory.origin()

local brick = PartFactory.make({
	Name = "KillBrick",
	Size = Vector3.new(6, 1, 6),
	Position = origin + Vector3.new(10, 0.5, 0),
	Anchored = true,
	BrickColor = BrickColor.new("Really red"),
	Material = Enum.Material.Neon,
})

local recent = {}

brick.Touched:Connect(function(hit)
	local character = hit.Parent
	local humanoid = character and character:FindFirstChildOfClass("Humanoid")
	if humanoid and humanoid.Health > 0 and not recent[humanoid] then
		recent[humanoid] = true
		local player = Players:GetPlayerFromCharacter(character)
		print(`{player and player.Name or character.Name} touched the kill brick`)
		humanoid.Health = 0
		task.delay(1, function()
			recent[humanoid] = nil
		end)
	end
end)

print("Kill brick ready at", brick.Position)
