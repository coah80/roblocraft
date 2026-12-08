local base = Instance.new("Part")
base.Size = Vector3.new(12, 1, 6)
base.Position = Vector3.new(0, 5, 0)
base.Anchored = true
base.TopSurface = Enum.SurfaceType.Studs
base.Parent = workspace
for index = 1, 9 do
    local brick = Instance.new("Part")
    brick.Size = Vector3.new(4, 1, 2)
    brick.Position = Vector3.new(0, 5 + index, 0)
    brick.BottomSurface = Enum.SurfaceType.Weld
    brick.Parent = workspace
    brick:MakeJoints()
end
