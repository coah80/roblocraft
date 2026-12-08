local Players = game:GetService("Players")
Players.CharacterAutoLoads = false
Players.RespawnTime = 2
Players.PlayerAdded:Connect(function(player)
    task.wait(2)
    player:LoadCharacter()
end)
