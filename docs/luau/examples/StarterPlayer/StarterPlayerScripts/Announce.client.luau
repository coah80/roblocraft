local players = game:GetService("Players")
local player = players.LocalPlayer
print(player.Name, player:WaitForChild("PlayerScripts").Name)
