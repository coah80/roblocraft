local part = Instance.new("Part", workspace)
part.Anchored = true
part.Position = Vector3.new(0, 190, 0)
part.Size = Vector3.new(16, 1, 16)
game:GetService("TweenService"):Create(part, TweenInfo.new(3, Enum.EasingStyle.Sine, Enum.EasingDirection.InOut, -1, true), {Position = Vector3.new(20, 190, 0), Color = Color3.new(0, 1, 0)}):Play()
