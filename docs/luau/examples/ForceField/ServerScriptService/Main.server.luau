local Players = game:GetService("Players")
Players.PlayerAdded:Connect(function(player)
    player.CharacterAdded:Connect(function(character)
        local shield = Instance.new("ForceField")
        shield.Parent = character
        task.delay(15, function() shield:Destroy() end)
    end)
end)
