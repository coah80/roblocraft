local CS = game:GetService("CollectionService")
task.wait(2)
local part = Instance.new("Part")
part.Name = "ReplicatedPart"
part.Anchored = true
part.Parent = workspace
CS:AddTag(part, "Ready")
part:SetAttribute("Revision", 1)
task.wait(1)
part:SetAttribute("Revision", 2)
