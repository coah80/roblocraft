local player = game:GetService("Players").LocalPlayer
local part = workspace:WaitForChild("Adorned")
for _, name in {"Handles", "ArcHandles"} do
    local handles = Instance.new(name, player:WaitForChild("PlayerGui"))
    handles.Adornee = part
    handles.MouseEnter:Connect(function(axis) print(name, "enter", axis) end)
    handles.MouseLeave:Connect(function(axis) print(name, "leave", axis) end)
    handles.MouseButton1Down:Connect(function(axis) print(name, "down", axis) end)
    handles.MouseButton1Up:Connect(function(axis) print(name, "up", axis) end)
    local initial
    handles.MouseButton1Down:Connect(function() initial = part.CFrame end)
    handles.MouseDrag:Connect(function(axis, amount, radius)
        print(name, "drag", axis, amount, radius)
        if name == "Handles" then
            part.CFrame = initial + Vector3.FromNormalId(axis) * amount
        else
            part.CFrame = initial * CFrame.fromAxisAngle(Vector3.FromAxis(axis), amount)
        end
    end)
end
