local storage = game:GetService("ReplicatedStorage")
local ping = Instance.new("RemoteEvent")
ping.Name = "Ping"
ping.Parent = storage
ping.OnServerEvent:Connect(function(player, text)
	ping:FireClient(player, "echo " .. tostring(text))
end)
local ask = Instance.new("RemoteFunction")
ask.Name = "Ask"
ask.Parent = storage
ask.OnServerInvoke = function(player, n)
	return player.Name, n * 2
end
local drop = Instance.new("UnreliableRemoteEvent")
drop.Name = "Drop"
drop.Parent = storage
drop.OnServerEvent:Connect(function(player, n)
	drop:FireClient(player, n)
end)
