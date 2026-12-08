local tool = Instance.new("Tool")
tool.Name = "Script sword"
tool.ToolTip = "A sword made by Luau"
tool.Grip = CFrame.new(0, 0, -1)
local handle = Instance.new("Part")
handle.Name = "Handle"
handle.Size = Vector3.new(0.35, 0.35, 4)
handle.Color = Color3.fromRGB(215, 220, 230)
handle.CanCollide = true
handle.Parent = tool
local server = Instance.new("Script")
server.Name = "Damage"
server.Source = [[
local tool = script.Parent
local attacking = false
local hit = {}
tool.Activated:Connect(function()
    print("server Activated", tool.Parent.Name)
    attacking = true
    hit = {}
    task.delay(0.3, function() attacking = false end)
end)
tool.Handle.Touched:Connect(function(part)
    if not attacking or not part.Parent or part:IsDescendantOf(tool.Parent) then return end
    local humanoid = part.Parent:FindFirstChildOfClass("Humanoid")
    if humanoid and not hit[humanoid] then
        hit[humanoid] = true
        humanoid:TakeDamage(10)
    end
end)
tool.Equipped:Connect(function(mouse) print("server Equipped", mouse) end)
tool.Unequipped:Connect(function() attacking = false end)
]]
server.Parent = tool
local client = Instance.new("LocalScript")
client.Name = "Input"
client.Source = [[
local tool = script.Parent
tool.Activated:Connect(function()
    print("client Activated", tool.Parent.Name)
    local animation = Instance.new("StringValue")
    animation.Name = "toolanim"
    animation.Value = "Slash"
    animation.Parent = tool
end)
tool.Equipped:Connect(function(mouse) print("client Equipped", mouse) end)
]]
client.Parent = tool
tool.Parent = game:GetService("StarterPack")
