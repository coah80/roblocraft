local ws = game:GetService("Workspace")
local dummy = Instance.new("Model")
dummy.Name = "Walker"
dummy.Parent = ws
local function limb(name, x, y, z)
    local p = Instance.new("Part")
    p.Name = name
    p.Size = Vector3.new(1, 2, 1)
    if name == "Torso" then p.Size = Vector3.new(2, 2, 1) end
    if name == "Head" then p.Size = Vector3.new(2, 1, 1) end
    p.CFrame = CFrame.new(x, y, z)
    p.Parent = dummy
    return p
end
limb("Torso", 0, 8, 0)
limb("Head", 0, 9.5, 0)
limb("Left Arm", -1.5, 8, 0)
limb("Right Arm", 1.5, 8, 0)
limb("Left Leg", -0.5, 6, 0)
limb("Right Leg", 0.5, 6, 0)
limb("HumanoidRootPart", 0, 8, 0)
local hum = Instance.new("Humanoid")
hum.DisplayName = "Walker"
hum.Parent = dummy
while true do
    hum:MoveTo(Vector3.new(20, 8, 0))
    hum.MoveToFinished:Wait()
    hum:MoveTo(Vector3.new(-20, 8, 0))
    hum.MoveToFinished:Wait()
end
