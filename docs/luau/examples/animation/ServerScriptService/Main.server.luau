game:GetService("Players").PlayerAdded:Connect(function(player)
    player.CharacterAdded:Connect(function(character)
        local animation = Instance.new("Animation")
        animation.AnimationId = "rbxassetid://507771019"
        local track = character.Humanoid.Animator:LoadAnimation(animation)
        track.Priority = Enum.AnimationPriority.Action
        track.Looped = true
        track:Play(0.2)
    end)
end)
