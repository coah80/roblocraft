local actor = Instance.new("Actor")
actor.Parent = workspace

local script = Instance.new("Script")
script.Source = [[
local actor = script:GetActor()
actor:BindToMessage("ping", function(n)
	print("ping", n)
	local t = SharedTable.new()
	t.count = 1
	SharedTable.increment(t, "count", 2)
	print("count", t.count)
	task.desynchronize()
	print("parallel", t.count)
	task.synchronize()
	print("serial", actor.Name)
end)
]]
script.Parent = actor

actor:SendMessage("ping", 4)
print("sent")
