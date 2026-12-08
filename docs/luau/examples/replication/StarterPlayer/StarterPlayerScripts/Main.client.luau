local CS = game:GetService("CollectionService")
workspace.ChildAdded:Connect(function(part)
    if part.Name ~= "ReplicatedPart" then return end
    print("created", CS:HasTag(part, "Ready"), part:GetAttribute("Revision"))
    part:GetAttributeChangedSignal("Revision"):Connect(function()
        print("updated", part:GetAttribute("Revision"))
    end)
end)
