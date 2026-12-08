local DataStoreService = game:GetService("DataStoreService")
local Players = game:GetService("Players")
local store = DataStoreService:GetDataStore("PlayerData", "global")

local function load(player)
	local key = "player_" .. player.UserId
	local data = store:GetAsync(key)
	local leaderstats = Instance.new("Folder")
	leaderstats.Name = "leaderstats"
	local coins = Instance.new("IntValue")
	coins.Name = "Coins"
	coins.Value = type(data) == "table" and data.coins or 0
	coins.Parent = leaderstats
	leaderstats.Parent = player
	coins.Changed:Connect(function()
		store:SetAsync(key, { coins = coins.Value })
	end)
end

Players.PlayerAdded:Connect(load)
for _, player in Players:GetPlayers() do
	load(player)
end
