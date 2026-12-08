local Players = game:GetService("Players")

local PartFactory = {}

function PartFactory.origin()
	local player = Players:GetPlayers()[1] or Players.PlayerAdded:Wait()
	local character = player.Character or player.CharacterAdded:Wait()
	local root = character:WaitForChild("HumanoidRootPart")
	return root.Position - Vector3.new(0, 3, 0)
end

function PartFactory.make(props)
	local part = Instance.new("Part")
	for key, value in props do
		if key ~= "Parent" then
			part[key] = value
		end
	end
	part.Parent = props.Parent or workspace
	return part
end

return PartFactory
