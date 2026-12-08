local part = Instance.new("Part")
part.CFrame = CFrame.new(0, 5, 0)
part.Anchored = true
part.Parent = workspace

local player = Instance.new("AudioPlayer")
player.Asset = "rbxassetid://0"
player.Volume = 0.8
player.Parent = part

local distortion = Instance.new("AudioDistortion")
distortion.Level = 0.4
distortion.Parent = part

local emitter = Instance.new("AudioEmitter")
emitter.Parent = part

local wireA = Instance.new("Wire")
wireA.SourceInstance = player
wireA.TargetInstance = distortion
wireA.Parent = part

local wireB = Instance.new("Wire")
wireB.SourceInstance = distortion
wireB.TargetInstance = emitter
wireB.Parent = part

local listener = Instance.new("AudioListener")
listener.Parent = part
local output = Instance.new("AudioDeviceOutput")
output.Parent = part
local wireC = Instance.new("Wire")
wireC.SourceInstance = listener
wireC.TargetInstance = output
wireC.Parent = part

player:Play()
print("audio", player.IsPlaying, #player:GetConnectedWires("Output"))

local legacy = Instance.new("Sound")
legacy.SoundId = "rbxassetid://0"
legacy.Parent = part
local eq = Instance.new("EqualizerSoundEffect")
eq.LowGain = -6
eq.Parent = legacy
legacy:Play()
print("legacy", legacy.IsPlaying)
