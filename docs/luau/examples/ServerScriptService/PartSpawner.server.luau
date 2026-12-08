local Debris = game:GetService("Debris")
local PartFactory = require(script.Parent.PartFactory)

local origin = PartFactory.origin()

local pad = PartFactory.make({
	Name = "SpawnerPad",
	Size = Vector3.new(4, 1, 4),
	Position = origin + Vector3.new(-10, 0.5, 0),
	Anchored = true,
	BrickColor = BrickColor.new("Bright blue"),
	Material = Enum.Material.SmoothPlastic,
})

local colors = { "Bright red", "Bright yellow", "Bright green", "Bright orange", "Lime green", "Hot pink" }
local spawned = 0

while true do
	spawned += 1
	local drop = PartFactory.make({
		Name = "Drop" .. spawned,
		Size = Vector3.new(2, 2, 2),
		Position = pad.Position + Vector3.new(math.random(-1, 1), 12, math.random(-1, 1)),
		BrickColor = BrickColor.new(colors[(spawned - 1) % #colors + 1]),
	})
	Debris:AddItem(drop, 15)
	task.wait(2)
end
