local first = Instance.new("Part", workspace)
first.Anchored = true
first.Position = Vector3.new(-8, 10, 0)
local second = first:Clone()
second.Parent = workspace
second.Position = Vector3.new(8, 10, 0)
local a = Instance.new("Attachment", first)
local b = Instance.new("Attachment", second)
local lower = Instance.new("Attachment", second)
lower.Position = Vector3.new(0, -2, 0)
local beam = Instance.new("Beam", first)
beam.Attachment0 = a
beam.Attachment1 = b
beam.CurveSize0 = 8
beam.CurveSize1 = 8
beam.FaceCamera = true
beam.Color = ColorSequence.new(Color3.new(0, 1, 1), Color3.new(1, 0, 1))
beam.Transparency = NumberSequence.new(0.1)
local trail = Instance.new("Trail", second)
trail.Attachment0 = b
trail.Attachment1 = lower
trail.Color = beam.Color
trail.Transparency = NumberSequence.new(0, 1)
trail.WidthScale = NumberSequence.new(1, 0)
trail.Lifetime = 2
task.spawn(function()
    local time = 0
    while true do
        time += task.wait()
        second.Position = Vector3.new(8, 10 + math.sin(time * 2) * 3, math.cos(time * 2) * 6)
    end
end)
