print("replicated first", game:GetService("RunService"):IsClient())
local storage = game:GetService("ReplicatedStorage")
local marker = storage:WaitForChild("Phase2Ready")
print(marker.Name)
