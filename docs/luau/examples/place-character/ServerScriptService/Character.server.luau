local Players = game:GetService("Players")
local StarterPlayer = game:GetService("StarterPlayer")
StarterPlayer.CharacterWalkSpeed = 20
StarterPlayer.CharacterUseJumpPower = false
StarterPlayer.CharacterJumpHeight = 8
Players.PlayerAdded:Connect(function(player)
    player.CharacterAdded:Connect(function(character)
        local humanoid = character:WaitForChild("Humanoid")
        print(player.Name, humanoid.RigType, humanoid.WalkSpeed, humanoid.JumpHeight)
    end)
end)
