local bin = Instance.new("HopperBin")
bin.Name = "Click logger"
bin.BinType = Enum.BinType.Script
local input = Instance.new("LocalScript")
input.Name = "Input"
input.Source = [[
local bin = script.Parent
local click
bin.Selected:Connect(function(mouse)
    print("Selected", mouse)
    click = mouse.Button1Down:Connect(function() print("HopperBin click", mouse.Hit) end)
end)
bin.Deselected:Connect(function()
    if click then click:Disconnect() click = nil end
    print("Deselected")
end)
]]
input.Parent = bin
bin.Parent = game:GetService("StarterPack")
