local uis = game:GetService("UserInputService")
local cas = game:GetService("ContextActionService")
local players = game:GetService("Players")
uis.InputBegan:Connect(function(input, processed)
	print(input.KeyCode.Name, input.UserInputType.Name, processed)
end)
cas:BindActionAtPriority("FreezeJump", function(_name, state, _input)
	if state == Enum.UserInputState.Begin then
		print("jump eaten")
	end
	return Enum.ContextActionResult.Sink
end, false, 3000, Enum.KeyCode.Space)
local mouse = players.LocalPlayer:GetMouse()
mouse.Move:Connect(function()
	print(mouse.Hit.Position, mouse.Target)
end)
