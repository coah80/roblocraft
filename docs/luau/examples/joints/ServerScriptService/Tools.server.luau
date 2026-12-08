local Players = game:GetService("Players")
local Inserts = game:GetService("InsertService")

local done = {}
local function mark(name, ok, detail)
	if done[name] then return end
	done[name] = true
	print("E_TOOL", name, ok and "PASS" or "FAIL", detail or "")
end

local sword, rocketTool
local ok, err = pcall(function()
	local holder = game:GetService("ServerStorage")
	local model = Inserts:LoadAsset(47433)
	sword = model:FindFirstChildWhichIsA("Tool", true)
	sword.Parent = holder
	local rmodel = Inserts:LoadAsset(47637)
	rocketTool = rmodel:FindFirstChildWhichIsA("Tool", true)
	rocketTool.Parent = holder
end)
if not ok then
	mark("load_assets", false, tostring(err))
	return
end

local function countBodyForces()
	local n = 0
	for _, d in ipairs(workspace:GetDescendants()) do
		if d:IsA("BodyForce") then n += 1 end
	end
	return n
end

Players.PlayerAdded:Connect(function(player)
	local function onCharacter(char)
		task.delay(1.5, function()
			local backpack = player:FindFirstChild("Backpack") or player:WaitForChild("Backpack", 5)
			if not backpack then mark("backpack", false, "no backpack") return end
			sword.Parent = backpack
			rocketTool.Parent = backpack
			local humanoid = char:FindFirstChildOfClass("Humanoid")
			if not humanoid then mark("humanoid", false) return end
			humanoid:EquipTool(sword)
			task.wait(0.5)
			local arm = char:FindFirstChild("Right Arm") or char:FindFirstChild("RightHand") or char:FindFirstChild("RightLowerArm")
			local grip = arm and arm:FindFirstChild("RightGrip")
			mark("right_grip", grip ~= nil and grip:IsA("Weld"), grip and grip.ClassName or "missing")
			local handle = sword:FindFirstChild("Handle")
			mark("handle_welded", handle ~= nil and grip ~= nil and grip.Part1 == handle, grip and tostring(grip.Part1) or "no grip")
			mark("grip_active", grip ~= nil and grip.Active == true, grip and tostring(grip.Active) or "no grip")

			local dummy = Instance.new("Model")
			dummy.Name = "E_Dummy"
			local dt = Instance.new("Part")
			dt.Name = "Torso"
			dt.Size = Vector3.new(2, 2, 1)
			dt.CFrame = sword.Handle.CFrame
			dt.Anchored = true
			dt.Parent = dummy
			local dh = Instance.new("Humanoid")
			dh.Parent = dummy
			local hp0 = dh.Health
			dummy.Parent = workspace
			task.wait(0.3)
			sword:Activate()
			task.wait(0.8)
			mark("sword_damage", dh.Health < hp0, "hp " .. hp0 .. " -> " .. dh.Health)
			dummy:Destroy()

			local before = countBodyForces()
			rocketTool.Parent = backpack
			humanoid:UnequipTools()
			task.wait(0.3)
			humanoid:EquipTool(rocketTool)
			task.wait(0.5)
			mark("rocket_equipped", rocketTool.Parent == char, tostring(rocketTool.Parent))
			rocketTool:Activate()
			task.wait(1.5)
			local after = countBodyForces()
			mark("rocket_bodyforce", after > before, "before=" .. before .. " after=" .. after)
		end)
	end
	if player.Character then onCharacter(player.Character) end
	player.CharacterAdded:Connect(onCharacter)
end)
