for index, style in {Enum.DragDetectorDragStyle.TranslateLine, Enum.DragDetectorDragStyle.TranslatePlane, Enum.DragDetectorDragStyle.TranslatePlaneOrLine, Enum.DragDetectorDragStyle.TranslateLineOrPlane, Enum.DragDetectorDragStyle.TranslateViewPlane, Enum.DragDetectorDragStyle.RotateAxis, Enum.DragDetectorDragStyle.RotateTrackball, Enum.DragDetectorDragStyle.Scriptable, Enum.DragDetectorDragStyle.BestForDevice} do
    local part = Instance.new("Part")
    part.Name = style.Name
    part.Anchored = true
    part.Size = Vector3.new(2, 2, 2)
    part.Position = Vector3.new((index - 5) * 4, 3, -8)
    part.Parent = workspace
    local drag = Instance.new("DragDetector", part)
    drag.DragStyle = style
    drag.ResponseStyle = Enum.DragDetectorResponseStyle.Geometric
    if style == Enum.DragDetectorDragStyle.Scriptable then
        drag:SetDragStyleFunction(function(ray) return CFrame.new(ray.Origin + ray.Direction * 8) end)
    end
    drag.DragStart:Connect(function(player, ray, view, hit, clicked) print(style.Name, "start", player.Name, typeof(ray), clicked.Name) end)
    drag.DragContinue:Connect(function(player) print(style.Name, "continue", player.Name, drag.DragFrame) end)
    drag.DragEnd:Connect(function(player) print(style.Name, "end", player.Name) end)
end
