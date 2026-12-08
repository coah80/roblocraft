local Players = game:GetService("Players")
local player = Players:GetPlayers()[1] or Players.PlayerAdded:Wait()
local character = player.Character or player.CharacterAdded:Wait()
local humanoid = character.Humanoid
humanoid.AutoRotate = false
humanoid.HipHeight = 1
humanoid:SetStateEnabled(Enum.HumanoidStateType.Jumping, false)
humanoid:Move(Vector3.new(1, 0, 0))
task.wait(3)
humanoid:Move(Vector3.zero)
print(humanoid.FloorMaterial)
