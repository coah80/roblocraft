local Teams = game:GetService("Teams")
local red = Instance.new("Team")
red.Name = "Red"
red.TeamColor = BrickColor.new("Bright red")
red.AutoAssignable = true
red.Parent = Teams
local blue = Instance.new("Team")
blue.Name = "Blue"
blue.TeamColor = BrickColor.new("Bright blue")
blue.AutoAssignable = true
blue.Parent = Teams

local function spawnPad(name, color, x)
	local pad = Instance.new("SpawnLocation")
	pad.Name = name
	pad.Anchored = true
	pad.Size = Vector3.new(6, 1, 6)
	pad.Position = Vector3.new(x, 1, 0)
	pad.TeamColor = BrickColor.new(color)
	pad.Neutral = false
	pad.AllowTeamChangeOnTouch = true
	pad.Parent = workspace
end

spawnPad("RedSpawn", "Bright red", -12)
spawnPad("BlueSpawn", "Bright blue", 12)
