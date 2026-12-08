local Players = game:GetService("Players")

Players.PlayerAdded:Connect(function(player)
	player.CharacterAdded:Connect(function(char)
		task.delay(3, function()
			local root = char:FindFirstChild("HumanoidRootPart")
			if not root then print("E_FLING FAIL no root") return end
			local y0 = root.Position.Y
			local bv = Instance.new("BodyVelocity")
			bv.Velocity = Vector3.new(0, 60, 0)
			bv.MaxForce = Vector3.new(0, 1e9, 0)
			bv.Parent = root
			task.delay(0.8, function()
				local dy = root.Position.Y - y0
				print("E_FLING", dy > 3 and "PASS" or "FAIL", dy)
				bv:Destroy()
			end)
		end)
	end)
end)
