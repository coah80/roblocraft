local Players = game:GetService("Players")

local player = Players.LocalPlayer
local gui = Instance.new("ScreenGui")
gui.Name = "Path2D"
gui.ResetOnSpawn = false
gui.Parent = player:WaitForChild("PlayerGui")

local frame = Instance.new("Frame")
frame.Name = "Curve"
frame.BackgroundTransparency = 1
frame.Size = UDim2.fromOffset(220, 120)
frame.Position = UDim2.fromOffset(24, 24)
frame.Parent = gui

local path = Instance.new("Path2D")
path.Color3 = Color3.fromRGB(255, 214, 96)
path.Thickness = 4
path.Closed = false
path.Parent = frame
path:SetControlPoints({
	Path2DControlPoint.new(UDim2.fromOffset(8, 96)),
	Path2DControlPoint.new(UDim2.fromOffset(80, 16), UDim2.fromOffset(-30, 0), UDim2.fromOffset(30, 0)),
	Path2DControlPoint.new(UDim2.fromOffset(200, 80)),
})
path:InsertControlPoint(2, Path2DControlPoint.new(UDim2.fromOffset(40, 70)))
print("path2d", path:GetSegmentCount(), path:GetLength())
