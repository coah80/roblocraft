local explosion = Instance.new("Explosion")
explosion.BlastPressure = 0
explosion.DestroyJointRadiusPercent = 0
explosion.Position = Vector3.new(0, 10, 0)
explosion.AncestryChanged:Connect(function()
    print("Explosion parent", explosion.Parent)
end)
explosion.Parent = workspace
