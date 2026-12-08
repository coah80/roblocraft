local player = game:GetService("Players").LocalPlayer
local screen = Instance.new("ScreenGui", player:WaitForChild("PlayerGui"))
for index, style in {Enum.UIDragDetectorDragStyle.TranslatePlane, Enum.UIDragDetectorDragStyle.TranslateLine, Enum.UIDragDetectorDragStyle.Rotate, Enum.UIDragDetectorDragStyle.Scriptable} do
    local frame = Instance.new("TextButton", screen)
    frame.Text = style.Name
    frame.Position = UDim2.fromOffset(50 + (index - 1) * 160, 80)
    frame.Size = UDim2.fromOffset(140, 70)
    frame.TextSize = 18
    local drag = Instance.new("UIDragDetector", frame)
    drag.DragStyle = style
    if style == Enum.UIDragDetectorDragStyle.Scriptable then
        drag:SetDragStyleFunction(function(position) return UDim2.fromOffset(position.X - 70, position.Y - 35), 0 end)
    end
    drag.DragStart:Connect(function(position) print(style.Name, "start", position) end)
    drag.DragContinue:Connect(function(position) print(style.Name, "continue", position, drag.DragUDim2) end)
    drag.DragEnd:Connect(function(position) print(style.Name, "end", position) end)
end
