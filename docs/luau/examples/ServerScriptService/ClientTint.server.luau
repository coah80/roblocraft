local paint = Instance.new("Script")
paint.Name = "ClientTint"
paint.RunContext = Enum.RunContext.Client
paint.Source = [[
local part = workspace:WaitForChild("Baseplate")
part.Color = Color3.fromRGB(80, 170, 255)
local localPart = Instance.new("Part")
localPart.Size = Vector3.new(4, 1, 4)
localPart.CFrame = CFrame.new(0, 8, 0)
localPart.Anchored = true
localPart.Parent = workspace
]]
paint.Parent = workspace
