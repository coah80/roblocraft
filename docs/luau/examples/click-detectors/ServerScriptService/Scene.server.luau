local part = Instance.new("Part")
part.Name = "Button"
part.Anchored = true
part.Position = Vector3.new(0, 3, -6)
part.Parent = workspace
local click = Instance.new("ClickDetector", part)
click.MaxActivationDistance = 32
click.MouseClick:Connect(function(player)
    part.Color = Color3.fromRGB(50, 220, 90)
    print("MouseClick", player.Name)
end)
click.RightMouseClick:Connect(function(player)
    part.Color = Color3.fromRGB(220, 80, 50)
    print("RightMouseClick", player.Name)
end)
click.MouseHoverEnter:Connect(function(player) print("MouseHoverEnter", player.Name) end)
click.MouseHoverLeave:Connect(function(player) print("MouseHoverLeave", player.Name) end)
