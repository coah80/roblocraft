local part = Instance.new("Part", workspace)
part.Name = "Adorned"
part.Anchored = true
part.Size = Vector3.new(3, 3, 3)
part.Position = Vector3.new(0, 4, -8)
local names = {"SelectionBox", "SelectionSphere", "BoxHandleAdornment", "SphereHandleAdornment", "CylinderHandleAdornment", "ConeHandleAdornment", "LineHandleAdornment", "ImageHandleAdornment", "PyramidHandleAdornment", "WireframeHandleAdornment"}
for index, name in names do
    local adornment = Instance.new(name, part)
    adornment.Adornee = part
    adornment.Color3 = Color3.fromHSV(index / #names, 0.8, 1)
    adornment.Transparency = 0.3
    if adornment:IsA("HandleAdornment") then
        adornment.CFrame = CFrame.new((index - 6) * 3, 0, 0)
    end
    if name == "WireframeHandleAdornment" then
        adornment:AddPath({Vector3.new(-1, 0, 0), Vector3.new(0, 2, 0), Vector3.new(1, 0, 0), Vector3.new(-1, 0, 0)})
        adornment:AddText(Vector3.new(0, 2.5, 0), "Wireframe", 14, Color3.new(1, 1, 1))
    end
    print("Adornment", name)
end
