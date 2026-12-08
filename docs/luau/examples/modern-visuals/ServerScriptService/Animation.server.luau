local model = Instance.new("Model", workspace)
model.Name = "M3Animation"
local root = Instance.new("Part", model)
root.Name = "Root"
root.Anchored = true
root.Position = Vector3.new(8, 4, 8)
local arm = Instance.new("Part", model)
arm.Name = "Arm"
arm.Size = Vector3.new(1, 4, 1)
local joint = Instance.new("Motor6D", root)
joint.Part0 = root
joint.Part1 = arm
joint.C0 = CFrame.new(0, 2, 0)
local controller = Instance.new("AnimationController", model)
local animator = Instance.new("Animator", controller)
local sequence = Instance.new("KeyframeSequence")
sequence.Loop = true
sequence.Priority = Enum.AnimationPriority.Action
for index = 0, 2 do
    local key = Instance.new("Keyframe")
    key.Time = index
    key.Name = "Key" .. index
    local pose = Instance.new("Pose")
    pose.Name = "Arm"
    pose.CFrame = CFrame.Angles(0, 0, index == 1 and math.pi / 2 or 0)
    key:AddPose(pose)
    sequence:AddKeyframe(key)
end
local animation = Instance.new("Animation")
animation.AnimationId = game:GetService("KeyframeSequenceProvider"):RegisterKeyframeSequence(sequence)
local track = animator:LoadAnimation(animation)
track:Play(0)
print("M3 embedded animation", track.Length)
