local Players = game:GetService("Players")
local player = Players:GetPlayers()[1] or Players.PlayerAdded:Wait()
local character = player.Character or player.CharacterAdded:Wait()
local seat = Instance.new("VehicleSeat")
seat.Anchored = true
seat.CFrame = character.HumanoidRootPart.CFrame * CFrame.new(0, -2, 0)
seat.Parent = workspace
seat:Sit(character.Humanoid)
game:GetService("RunService").Heartbeat:Connect(function(dt)
    seat.CFrame *= CFrame.new(seat.SteerFloat * dt * 4, 0, -seat.ThrottleFloat * dt * 8)
end)
