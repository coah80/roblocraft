for index, mode in {Enum.HighlightDepthMode.AlwaysOnTop, Enum.HighlightDepthMode.Occluded} do
    local model = Instance.new("Model", workspace)
    model.Name = mode.Name
    for piece = 1, 3 do
        local part = Instance.new("Part", model)
        part.Anchored = true
        part.Size = Vector3.new(2, 2, 2)
        part.Position = Vector3.new(index * 5 - 7, piece * 2, -8)
    end
    local highlight = Instance.new("Highlight", model)
    highlight.DepthMode = mode
    highlight.FillColor = Color3.fromRGB(255, 100, 50)
    highlight.FillTransparency = 0.5
    highlight.OutlineColor = Color3.new(1, 1, 1)
    highlight.OutlineTransparency = 0
    print("Highlight", mode.Name)
end
