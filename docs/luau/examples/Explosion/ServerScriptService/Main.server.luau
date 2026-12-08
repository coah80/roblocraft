local Players = game:GetService("Players")
local player = Players:GetPlayers()[1] or Players.PlayerAdded:Wait()
local character = player.Character or player.CharacterAdded:Wait()
local explosion = Instance.new("Explosion")
explosion.Position = character.HumanoidRootPart.Position + Vector3.new(12, 0, 0)
explosion.BlastRadius = 8
explosion.DestroyJointRadiusPercent = 0
explosion.Hit:Connect(function(part, distance) print(part.Name, distance) end)
explosion.Parent = workspace
