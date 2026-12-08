local ws = game:GetService("Workspace")

local ok, err = pcall(function()
	local grid = {}
	for k = 0, 4 do
		for i = 0, 9 do
			for j = 0, 9 do
				local p = Instance.new("Part")
				p.Size = Vector3.new(2, 2, 2)
				p.CFrame = CFrame.new(-200 + i * 6, 50 + k * 5, -160 + j * 6)
				p.Parent = ws
				grid[k * 100 + i * 10 + j] = p
				if i > 0 then
					local w = Instance.new("Weld")
					w.Part0 = grid[k * 100 + (i - 1) * 10 + j]
					w.Part1 = p
					w.Parent = p
				end
				if j > 0 then
					local w = Instance.new("Weld")
					w.Part0 = grid[k * 100 + i * 10 + j - 1]
					w.Part1 = p
					w.Parent = p
				end
				if k > 0 then
					local w = Instance.new("Weld")
					w.Part0 = grid[(k - 1) * 100 + i * 10 + j]
					w.Part1 = p
					w.Parent = p
				end
			end
		end
	end
	for i = 1, 100 do
		local axle = Instance.new("Part")
		axle.Size = Vector3.new(1, 2, 1)
		axle.CFrame = CFrame.new(-200 + (i % 10) * 8, 30, -80 + math.floor(i / 10) * 8)
		axle.Anchored = true
		axle.Parent = ws
		local att0 = Instance.new("Attachment")
		att0.Parent = axle
		local wheel = Instance.new("Part")
		wheel.Size = Vector3.new(3, 3, 0.5)
		wheel.CFrame = axle.CFrame * CFrame.new(0, 0, 2.5)
		wheel.Parent = ws
		local att1 = Instance.new("Attachment")
		att1.Parent = wheel
		att1.WorldCFrame = CFrame.new(axle.CFrame.p)
		local h = Instance.new("HingeConstraint")
		h.Attachment0 = att0
		h.Attachment1 = att1
		h.ActuatorType = Enum.ActuatorType.Motor
		h.AngularVelocity = 2
		h.MotorMaxTorque = 1e7
		h.Parent = axle
	end
	print("E_PERF_SPAWNED parts=600 welds=1350 wheels=100")
end)
if not ok then print("E_PERF FAIL " .. tostring(err)) end
