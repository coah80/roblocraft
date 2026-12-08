local part = Instance.new("Part", workspace)
part.Anchored = true
part.Position = Vector3.new(0, 190, 0)
local attachment = Instance.new("Attachment", part)
attachment.Position = Vector3.new(0, 3, 0)
local light = Instance.new("PointLight", attachment)
light.Range = 16
light.Brightness = 1
task.wait(10)
light:Destroy()
