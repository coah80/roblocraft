local Players = game:GetService("Players")

print("Local Log shows LocalScript output for " .. Players.LocalPlayer.Name)
warn("Local warnings are orange, errors red")

task.delay(3, function()
	error("A client-side error")
end)
