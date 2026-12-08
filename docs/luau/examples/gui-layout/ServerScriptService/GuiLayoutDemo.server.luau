local Players = game:GetService("Players")

local function card(parent, name)
    local f = Instance.new("Frame")
    f.Name = name
    f.BorderSizePixel = 0
    f.Parent = parent
    local corner = Instance.new("UICorner")
    corner.CornerRadius = UDim.new(0, 10)
    corner.Parent = f
    local stroke = Instance.new("UIStroke")
    stroke.Thickness = 2
    stroke.Color = Color3.fromRGB(255, 255, 255)
    stroke.Transparency = 0.3
    stroke.Parent = f
    local grad = Instance.new("UIGradient")
    grad.Color = ColorSequence.new(Color3.fromRGB(70, 90, 200), Color3.fromRGB(130, 40, 160))
    grad.Rotation = 45
    grad.Parent = f
    return f
end

local function build(pg)
    local s = Instance.new("ScreenGui")
    s.Name = "LayoutDemo"
    s.IgnoreGuiInset = false
    s.ZIndexBehavior = Enum.ZIndexBehavior.Sibling
    local list = card(s, "ListPanel")
    list.Position = UDim2.new(0, 20, 0, 40)
    list.Size = UDim2.new(0, 220, 0, 300)
    local ll = Instance.new("UIListLayout")
    ll.Padding = UDim.new(0, 6)
    ll.HorizontalAlignment = Enum.HorizontalAlignment.Center
    ll.Parent = list
    local lp = Instance.new("UIPadding")
    lp.PaddingTop = UDim.new(0, 10)
    lp.PaddingBottom = UDim.new(0, 10)
    lp.Parent = list
    for i = 1, 8 do
        local b = Instance.new("TextButton")
        b.Name = "ListItem" .. i
        b.Text = "item " .. i
        b.Size = UDim2.new(0, 180, 0, 30)
        b.BackgroundColor3 = Color3.fromRGB(50, 60, 90)
        b.TextColor3 = Color3.fromRGB(255, 255, 255)
        b.Font = Enum.Font.SourceSans
        b.TextSize = 16
        b.BorderSizePixel = 0
        b.Parent = list
    end
    local grid = card(s, "GridInv")
    grid.Position = UDim2.new(0, 260, 0, 40)
    grid.Size = UDim2.new(0, 330, 0, 300)
    local gl = Instance.new("UIGridLayout")
    gl.CellSize = UDim2.new(0, 60, 0, 60)
    gl.CellPadding = UDim2.new(0, 8, 0, 8)
    gl.HorizontalAlignment = Enum.HorizontalAlignment.Center
    gl.Parent = grid
    local gp = Instance.new("UIPadding")
    gp.PaddingTop = UDim.new(0, 12)
    gp.PaddingLeft = UDim.new(0, 12)
    gp.PaddingRight = UDim.new(0, 12)
    gp.Parent = grid
    for i = 1, 15 do
        local c = Instance.new("Frame")
        c.Name = "Cell" .. i
        c.BackgroundColor3 = Color3.fromRGB(200, 60 + i * 8, 60)
        c.BorderSizePixel = 0
        c.Parent = grid
        local cc = Instance.new("UICorner")
        cc.CornerRadius = UDim.new(0, 6)
        cc.Parent = c
    end
    local pages = card(s, "Pages")
    pages.Position = UDim2.new(0, 620, 0, 40)
    pages.Size = UDim2.new(0, 300, 0, 180)
    pages.ClipsDescendants = true
    local pl = Instance.new("UIPageLayout")
    pl.Padding = UDim.new(0, 12)
    pl.TweenTime = 0.6
    pl.EasingStyle = Enum.EasingStyle.Quad
    pl.Parent = pages
    local names = {"PageOne", "PageTwo", "PageThree"}
    local texts = {"page 1 - left arrow / Next()", "page 2 - middle", "page 3 - right arrow / Previous()"}
    for i, n in ipairs(names) do
        local p = Instance.new("TextLabel")
        p.Name = n
        p.Text = texts[i]
        p.Size = UDim2.new(1, 0, 1, 0)
        p.BackgroundColor3 = Color3.fromRGB(40 + i * 40, 60, 140)
        p.TextColor3 = Color3.fromRGB(255, 255, 255)
        p.Font = Enum.Font.SourceSansBold
        p.TextSize = 18
        p.BorderSizePixel = 0
        p.Parent = pages
    end
    local prev = Instance.new("TextButton")
    prev.Name = "PrevPage"
    prev.Text = "<"
    prev.Position = UDim2.new(0, 620, 0, 230)
    prev.Size = UDim2.new(0, 40, 0, 40)
    prev.Parent = s
    prev.Activated:Connect(function() pl:Previous() end)
    local nextb = Instance.new("TextButton")
    nextb.Name = "NextPage"
    nextb.Text = ">"
    nextb.Position = UDim2.new(0, 880, 0, 230)
    nextb.Size = UDim2.new(0, 40, 0, 40)
    nextb.Parent = s
    nextb.Activated:Connect(function() pl:Next() end)
    pl.PageEnter:Connect(function(page) print("pageenter", page.Name) end)
    local aspect = card(s, "AspectBox")
    aspect.Position = UDim2.new(0, 620, 0, 290)
    aspect.Size = UDim2.new(0, 300, 0, 100)
    local ar = Instance.new("UIAspectRatioConstraint")
    ar.AspectRatio = 1
    ar.AspectType = Enum.AspectType.FitWithinMaxSize
    ar.DominantAxis = Enum.DominantAxis.Height
    ar.Parent = aspect
    local at = Instance.new("TextLabel")
    at.Text = "square"
    at.Size = UDim2.new(1, 0, 1, 0)
    at.BackgroundTransparency = 1
    at.TextColor3 = Color3.fromRGB(255, 255, 255)
    at.TextScaled = true
    at.Parent = aspect
    local scaledPanel = card(s, "ScaledPanel")
    scaledPanel.Position = UDim2.new(0, 960, 0, 40)
    scaledPanel.Size = UDim2.new(0, 200, 0, 120)
    local us = Instance.new("UIScale")
    us.Scale = 1.5
    us.Parent = scaledPanel
    local st = Instance.new("TextLabel")
    st.Text = "1.5x scaled text"
    st.Size = UDim2.new(1, 0, 0, 24)
    st.TextSize = 14
    st.BackgroundTransparency = 1
    st.TextColor3 = Color3.fromRGB(255, 255, 255)
    st.Parent = scaledPanel
    local stStroke = Instance.new("UIStroke")
    stStroke.Thickness = 1.5
    stStroke.Color = Color3.fromRGB(255, 220, 0)
    stStroke.ApplyStrokeMode = Enum.ApplyStrokeMode.Contextual
    stStroke.Parent = st
    local auto = card(s, "AutoLabel")
    auto.Position = UDim2.new(0, 960, 0, 220)
    auto.Size = UDim2.new(0, 40, 0, 30)
    auto.AutomaticSize = Enum.AutomaticSize.XY
    local ap = Instance.new("UIPadding")
    ap.PaddingLeft = UDim.new(0, 12)
    ap.PaddingRight = UDim.new(0, 12)
    ap.PaddingTop = UDim.new(0, 6)
    ap.PaddingBottom = UDim.new(0, 6)
    ap.Parent = auto
    local at2 = Instance.new("TextLabel")
    at2.Text = "this label sizes itself"
    at2.BackgroundTransparency = 1
    at2.TextColor3 = Color3.fromRGB(255, 255, 255)
    at2.Font = Enum.Font.SourceSans
    at2.TextSize = 16
    at2.Parent = auto
    local scroll = card(s, "AutoScroll")
    scroll.Position = UDim2.new(0, 20, 0, 380)
    scroll.Size = UDim2.new(0, 220, 0, 200)
    scroll.Parent = s
    local sf = Instance.new("ScrollingFrame")
    sf.Size = UDim2.new(1, 0, 1, 0)
    sf.BackgroundTransparency = 1
    sf.ScrollBarThickness = 8
    sf.AutomaticCanvasSize = Enum.AutomaticSize.Y
    sf.CanvasSize = UDim2.new(0, 0, 0, 0)
    sf.ScrollingDirection = Enum.ScrollingDirection.Y
    sf.Parent = scroll
    local sll = Instance.new("UIListLayout")
    sll.Padding = UDim.new(0, 4)
    sll.Parent = sf
    local sp = Instance.new("UIPadding")
    sp.PaddingTop = UDim.new(0, 8)
    sp.PaddingLeft = UDim.new(0, 8)
    sp.Parent = sf
    for i = 1, 20 do
        local it = Instance.new("TextLabel")
        it.Name = "Row" .. i
        it.Text = "scroll row " .. i
        it.Size = UDim2.new(1, -20, 0, 26)
        it.BackgroundColor3 = Color3.fromRGB(60, 50, 80)
        it.TextColor3 = Color3.fromRGB(255, 255, 255)
        it.Font = Enum.Font.SourceSans
        it.TextSize = 14
        it.BorderSizePixel = 0
        it.TextXAlignment = Enum.TextXAlignment.Left
        it.Parent = sf
    end
    s.Parent = pg
    print("layout-demo-built")
end

Players.PlayerAdded:Connect(function(player)
    player.CharacterAdded:Connect(function()
        task.wait(1)
        local pg = player:FindFirstChild("PlayerGui")
        if pg and pg:FindFirstChild("LayoutDemo") == nil then build(pg) end
    end)
end)
