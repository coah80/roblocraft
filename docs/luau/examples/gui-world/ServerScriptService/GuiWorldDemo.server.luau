local Players = game:GetService("Players")
local StarterGui = game:GetService("StarterGui")

local base = Instance.new("Part")
base.Name = "GuiWorldBase"
base.Anchored = true
base.Size = Vector3.new(8, 1, 8)
base.Position = Vector3.new(0, 0.5, -10)
base.Parent = workspace

local pillar = Instance.new("Part")
pillar.Name = "BillboardPillar"
pillar.Anchored = true
pillar.Size = Vector3.new(1, 6, 1)
pillar.Position = Vector3.new(-4, 3.5, -10)
pillar.Parent = workspace

local billboard = Instance.new("BillboardGui")
billboard.Name = "NameTag"
billboard.Size = UDim2.new(4, 0, 1, 0)
billboard.StudsOffset = Vector3.new(0, 2.2, 0)
billboard.AlwaysOnTop = true
local tag = Instance.new("TextLabel")
tag.Name = "Label"
tag.Text = "NPC Steve"
tag.Size = UDim2.new(1, 0, 1, 0)
tag.BackgroundTransparency = 0.35
tag.BackgroundColor3 = Color3.fromRGB(30, 30, 30)
tag.TextColor3 = Color3.fromRGB(255, 255, 255)
tag.Font = Enum.Font.SourceSansBold
tag.TextSize = 32
tag.BorderSizePixel = 0
tag.Parent = billboard
billboard.Parent = pillar

local signPart = Instance.new("Part")
signPart.Name = "SignPart"
signPart.Anchored = true
signPart.Size = Vector3.new(4, 3, 0.5)
signPart.Position = Vector3.new(0, 2, -10)
signPart.Parent = workspace

local sign = Instance.new("SurfaceGui")
sign.Name = "Sign"
sign.Face = Enum.NormalId.Front
sign.SizingMode = Enum.SurfaceGuiSizingMode.PixelsPerStud
sign.PixelsPerStud = 50
sign.Active = true
local signBg = Instance.new("Frame")
signBg.Size = UDim2.new(1, 0, 1, 0)
signBg.BackgroundColor3 = Color3.fromRGB(64, 40, 20)
signBg.BorderSizePixel = 0
signBg.Parent = sign
local signText = Instance.new("TextLabel")
signText.Name = "Caption"
signText.Text = "press the button"
signText.Size = UDim2.new(1, 0, 0.4, 0)
signText.BackgroundTransparency = 1
signText.TextColor3 = Color3.fromRGB(255, 255, 255)
signText.Font = Enum.Font.SourceSansBold
signText.TextSize = 20
signText.Parent = signBg
local press = Instance.new("TextButton")
press.Name = "PressMe"
press.Text = "PRESS"
press.Size = UDim2.new(0.5, 0, 0.35, 0)
press.Position = UDim2.new(0.25, 0, 0.5, 0)
press.BackgroundColor3 = Color3.fromRGB(200, 40, 40)
press.TextColor3 = Color3.fromRGB(255, 255, 255)
press.Font = Enum.Font.SourceSansBold
press.TextSize = 24
press.BorderSizePixel = 0
press.Parent = signBg
sign.Parent = signPart

local shopPart = Instance.new("Part")
shopPart.Name = "ShopPart"
shopPart.Anchored = true
shopPart.Size = Vector3.new(4, 4, 0.5)
shopPart.Position = Vector3.new(5, 2.5, -10)
shopPart.Parent = workspace

local shop = Instance.new("SurfaceGui")
shop.Name = "Shop"
shop.Face = Enum.NormalId.Front
shop.CanvasSize = Vector2.new(400, 400)
shop.SizingMode = Enum.SurfaceGuiSizingMode.FixedSize
shop.Active = true
local list = Instance.new("UIListLayout")
list.Padding = UDim.new(0, 8)
list.HorizontalAlignment = Enum.HorizontalAlignment.Center
local pad = Instance.new("UIPadding")
pad.PaddingTop = UDim.new(0, 10)
local title = Instance.new("TextLabel")
title.Text = "SHOP"
title.Size = UDim2.new(1, 0, 0, 50)
title.BackgroundColor3 = Color3.fromRGB(20, 20, 40)
title.TextColor3 = Color3.fromRGB(255, 255, 255)
title.Font = Enum.Font.SourceSansBold
title.TextSize = 28
title.BorderSizePixel = 0
title.Parent = shop
list.Parent = shop
pad.Parent = shop
local items = {{"Sword", 100}, {"Shield", 150}, {"Potion", 25}}
for _, entry in ipairs(items) do
    local b = Instance.new("TextButton")
    b.Name = entry[1]
    b.Text = entry[1] .. " - " .. entry[2] .. "g"
    b.Size = UDim2.new(0.8, 0, 0, 44)
    b.BackgroundColor3 = Color3.fromRGB(40, 60, 100)
    b.TextColor3 = Color3.fromRGB(255, 255, 255)
    b.Font = Enum.Font.SourceSans
    b.TextSize = 20
    b.BorderSizePixel = 0
    b.Parent = shop
end
shop.Parent = shopPart

local function onJoin(player)
    task.wait(2)
    pcall(function()
        StarterGui:SetCore("SendNotification", {Title = "gui-world", Text = "welcome to the world gui demo", Duration = 5})
        StarterGui:SetCore("ChatMakeSystemMessage", {Text = "[gui-world] demo loaded - walk up to the sign and press the button"})
        StarterGui:SetCoreGuiEnabled(Enum.CoreGuiType.PlayerList, false)
    end)
end
if Players.LocalPlayer then
    onJoin(Players.LocalPlayer)
end
Players.PlayerAdded:Connect(onJoin)
