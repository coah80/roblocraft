local desc = Instance.new("HumanoidDescription")
desc.HeadColor = Color3.fromRGB(25, 50, 75)
desc.HeightScale = 1.1
local model = game:GetService("Players"):CreateHumanoidModelFromDescription(desc, Enum.HumanoidRigType.R6)
local humanoid = model:FindFirstChildOfClass("Humanoid")
local applied = humanoid:GetAppliedDescription()
print(model:FindFirstChild("Head").Name, applied.HeightScale, applied.HeadColor == desc.HeadColor)
applied.HeightScale = 2
print(humanoid:GetAppliedDescription().HeightScale)
humanoid:ApplyDescriptionReset(desc)
model:Destroy()
