local Players = game:GetService("Players")
local AssetService = game:GetService("AssetService")

local player = Players.LocalPlayer
local gui = Instance.new("ScreenGui")
gui.Name = "EditableImage"
gui.ResetOnSpawn = false
gui.Parent = player:WaitForChild("PlayerGui")

local image = AssetService:CreateEditableImage({Size = Vector2.new(64, 64)})
image:DrawRectangle(Vector2.zero, Vector2.new(64, 64), Color3.fromRGB(24, 36, 64), 0, Enum.ImageCombineType.Overwrite)
image:DrawCircle(Vector2.new(32, 32), 18, Color3.fromRGB(255, 196, 64), 0, Enum.ImageCombineType.AlphaBlend, Enum.AntiAliasing.Enabled)
image:DrawLine(Vector2.new(8, 50), Vector2.new(56, 14), Color3.new(1, 1, 1), 0, Enum.ImageCombineType.Overwrite, Enum.AntiAliasing.Enabled)

local label = Instance.new("ImageLabel")
label.Name = "Editable"
label.BackgroundTransparency = 1
label.Size = UDim2.fromOffset(128, 128)
label.Position = UDim2.fromOffset(24, 24)
label.ImageContent = Content.fromObject(image)
label.Parent = gui
print("editable image", image.Size.X, image.Size.Y)
