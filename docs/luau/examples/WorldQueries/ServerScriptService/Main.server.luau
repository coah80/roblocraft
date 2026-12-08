local part = Instance.new("Part")
part.Anchored = true
part.Position = Vector3.new(0, 20, 0)
part.Parent = workspace
local hit = workspace:Raycast(Vector3.new(0, 30, 0), Vector3.new(0, -20, 0))
if hit then print(hit.Instance, hit.Position, hit.Material, hit.Distance) end
local region = Region3.new(Vector3.new(-4, 16, -4), Vector3.new(4, 24, 4))
print(#workspace:FindPartsInRegion3(region))
