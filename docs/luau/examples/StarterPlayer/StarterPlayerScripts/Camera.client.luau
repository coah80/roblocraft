local run = game:GetService("RunService")
local camera = workspace.CurrentCamera
run:BindToRenderStep("WatchCamera", 200, function(dt)
	print(dt, camera.CFrame.Position, camera.FieldOfView, camera.ViewportSize)
end)
camera.CameraType = Enum.CameraType.Scriptable
camera.CFrame = CFrame.new(0, 20, 0) * CFrame.Angles(0, math.rad(45), 0)
camera.FieldOfView = 50
local root = game:GetService("Players").LocalPlayer.Character and game:GetService("Players").LocalPlayer.Character:FindFirstChild("HumanoidRootPart")
if root then
	camera.CameraSubject = root
	camera.CameraType = Enum.CameraType.Custom
end
