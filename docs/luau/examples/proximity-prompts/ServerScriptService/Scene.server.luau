for index, name in {"Door", "Drawer", "Key", "Closet"} do
    local part = Instance.new("Part")
    part.Name = name
    part.Anchored = true
    part.Size = Vector3.new(2, 3, 1)
    part.Position = Vector3.new((index - 2.5) * 4, 3, -6)
    part.Parent = workspace
    local prompt = Instance.new("ProximityPrompt")
    prompt.ActionText = name == "Key" and "Pick up" or "Open"
    prompt.ObjectText = name
    prompt.HoldDuration = name == "Closet" and 0.6 or 0
    prompt.Parent = part
    prompt.PromptButtonHoldBegan:Connect(function(player) print(name, "hold began", player.Name) end)
    prompt.PromptButtonHoldEnded:Connect(function(player) print(name, "hold ended", player.Name) end)
    prompt.Triggered:Connect(function(player)
        print(name, "triggered", player.Name)
        if name == "Key" then
            player:SetAttribute("HasKey", true)
            part:Destroy()
        else
            local open = not part:GetAttribute("Open")
            part:SetAttribute("Open", open)
            prompt.ActionText = open and "Close" or "Open"
            part.Transparency = open and 0.6 or 0
        end
    end)
    prompt.TriggerEnded:Connect(function(player) print(name, "trigger ended", player.Name) end)
end
