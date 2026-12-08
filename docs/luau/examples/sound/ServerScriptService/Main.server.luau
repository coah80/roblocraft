local part = Instance.new("Part", workspace)
part.Anchored = true
part.Position = Vector3.new(0, 190, 0)
local sound = Instance.new("Sound", part)
sound.SoundId = "rbxasset://sounds/action_jump.mp3"
sound.RollOffMode = Enum.RollOffMode.Linear
sound.RollOffMaxDistance = 40
sound.Looped = true
sound:Play()
