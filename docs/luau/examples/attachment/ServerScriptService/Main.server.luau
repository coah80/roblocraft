local part = Instance.new("Part", workspace)
part.Anchored = true
part.Position = Vector3.new(0, 190, 0)
local attachment = Instance.new("Attachment", part)
attachment.Position = Vector3.new(0, 4, 0)
print(attachment.WorldPosition)
Instance.new("Sparkles", attachment)
