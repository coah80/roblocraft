workspace.Terrain:FillBlock(CFrame.new(40, 20, 0), Vector3.new(16, 4, 16), Enum.Material.Grass)
workspace.Terrain:FillBall(Vector3.new(40, 28, 0), 4, Enum.Material.Rock)
print(workspace:Raycast(Vector3.new(40, 40, 0), Vector3.new(0, -40, 0)))
