local Players = game:GetService("Players")
local GuiService = game:GetService("GuiService")
local ContentProvider = game:GetService("ContentProvider")

local NET_IMAGE = "rbxassetid://7074764"
local BUILTIN = "rbxasset://textures/ui/settings/scroll/scroll-top.png"
local mainBuilds = 0
local keepBuilds = 0

local function frameProps(f, bg, border, mode, px)
    f.BackgroundColor3 = bg
    f.BorderColor3 = border
    f.BorderMode = Enum.BorderMode[mode]
    f.BorderSizePixel = px
end

local function label(parent, name, text, pos, size, font, px)
    local l = Instance.new("TextLabel")
    l.Name = name
    l.Text = text
    l.Position = pos
    l.Size = size
    l.Font = font
    l.TextSize = px
    l.BackgroundColor3 = Color3.fromRGB(40, 40, 40)
    l.TextColor3 = Color3.fromRGB(255, 255, 255)
    l.Parent = parent
    return l
end

local function buildMain(pg)
    mainBuilds = mainBuilds + 1
    local s = Instance.new("ScreenGui")
    s.Name = "DemoMain"
    s.DisplayOrder = 1
    s.IgnoreGuiInset = false
    s.ZIndexBehavior = Enum.ZIndexBehavior.Sibling
    local anchor = Instance.new("Frame")
    anchor.Name = "ProbeAnchor"
    anchor.AnchorPoint = Vector2.new(0.5, 0.5)
    anchor.Position = UDim2.new(0.5, 0, 0.5, 0)
    anchor.Size = UDim2.new(0, 200, 0, 100)
    frameProps(anchor, Color3.fromRGB(180, 40, 40), Color3.fromRGB(255, 255, 255), "Outline", 2)
    anchor.Parent = s
    local scaled = Instance.new("Frame")
    scaled.Name = "ProbeScale"
    scaled.Position = UDim2.new(0.25, 10, 0.1, 20)
    scaled.Size = UDim2.new(0.5, 0, 0.25, 0)
    frameProps(scaled, Color3.fromRGB(40, 140, 40), Color3.fromRGB(0, 0, 0), "Middle", 3)
    scaled.Parent = s
    local holder = Instance.new("Frame")
    holder.Name = "ProbeHolder"
    holder.Position = UDim2.new(0, 10, 0, 150)
    holder.Size = UDim2.new(0, 400, 0, 300)
    frameProps(holder, Color3.fromRGB(30, 30, 30), Color3.fromRGB(200, 200, 200), "Inset", 2)
    holder.Parent = s
    local constrained = Instance.new("Frame")
    constrained.Name = "ProbeConstraint"
    constrained.SizeConstraint = Enum.SizeConstraint.RelativeXX
    constrained.Size = UDim2.new(0, 0, 0.5, 0)
    constrained.Position = UDim2.new(0, 0, 0, 0)
    frameProps(constrained, Color3.fromRGB(60, 60, 180), Color3.fromRGB(255, 255, 0), "Outline", 1)
    constrained.Parent = holder
    local fonts = {"Legacy", "SourceSans", "SourceSansLight", "SourceSansSemibold", "SourceSansBold", "SourceSansItalic", "Arial", "ArialBold", "Gotham", "GothamBold", "Code", "BuilderSans"}
    for i, name in ipairs(fonts) do
        local item = Enum.Font[name]
        print("fontitem", i, name, item ~= nil)
        local l = label(s, "Font" .. name, name .. ": five dozen jugs 0123456789", UDim2.new(0, 420, 0, 40 + (i - 1) * 24), UDim2.new(0, 420, 0, 22), item, 18)
        l.BackgroundTransparency = 1
        l.BorderSizePixel = 0
    end
    local ts = label(s, "TextScaledDemo", "Scaled to fit this box even with a very long string of words", UDim2.new(0, 420, 0, 340), UDim2.new(0, 300, 0, 60), Enum.Font.SourceSansBold, 14)
    ts.TextScaled = true
    local wrap = label(s, "WrapDemo", "Wrapped paragraph: words break at spaces and averylongwordthatdoesnotfitisbroken across lines.", UDim2.new(0, 420, 0, 410), UDim2.new(0, 300, 0, 80), Enum.Font.SourceSans, 16)
    wrap.TextWrapped = true
    local trunc = label(s, "TruncEnd", "This long line is truncated at the end with an ellipsis", UDim2.new(0, 420, 0, 500), UDim2.new(0, 220, 0, 24), Enum.Font.SourceSans, 16)
    trunc.TextTruncate = Enum.TextTruncate.AtEnd
    local trunc2 = label(s, "TruncSplit", "This long line splits words when truncated", UDim2.new(0, 420, 0, 530), UDim2.new(0, 220, 0, 24), Enum.Font.SourceSans, 16)
    trunc2.TextTruncate = Enum.TextTruncate.SplitWord
    local rich = label(s, "RichDemo", "plain <b>bold</b> <i>italic</i> <u>under</u> <s>strike</s> <font color=\"#FF0000\">red</font> <font size=\"24\">big</font> <stroke color=\"#0000FF\" thickness=\"1\">stroked</stroke> <mark color=\"#FFFF00\">mark</mark> <uppercase>shout</uppercase> <smallcaps>caps</smallcaps> &lt;esc&gt;<br/>newline", UDim2.new(0, 10, 0, 470), UDim2.new(0, 380, 0, 120), Enum.Font.SourceSans, 16)
    rich.TextWrapped = true
    rich.RichText = true
    local stroke = label(s, "StrokeDemo", "Outlined text", UDim2.new(0, 10, 0, 600), UDim2.new(0, 300, 0, 30), Enum.Font.SourceSansBold, 22)
    stroke.TextStrokeColor3 = Color3.fromRGB(0, 0, 255)
    stroke.TextStrokeTransparency = 0
    local lh = label(s, "LineDemo", "Line one\nLine two spaced", UDim2.new(0, 10, 0, 640), UDim2.new(0, 300, 0, 60), Enum.Font.SourceSans, 16)
    lh.LineHeight = 2
    local mg = label(s, "GraphemeDemo", "abcdefghijklmnop", UDim2.new(0, 330, 0, 600), UDim2.new(0, 300, 0, 30), Enum.Font.SourceSans, 16)
    mg.MaxVisibleGraphemes = 10
    local modes = {"Stretch", "Slice", "Tile", "Fit", "Crop"}
    for i, mode in ipairs(modes) do
        local im = Instance.new("ImageLabel")
        im.Name = "Scale" .. mode
        im.Image = BUILTIN
        im.ScaleType = Enum.ScaleType[mode]
        im.Position = UDim2.new(0, 760 + ((i - 1) % 3) * 160, 0, 40 + math.floor((i - 1) / 3) * 160)
        im.Size = UDim2.new(0, 150, 0, 150)
        im.BackgroundColor3 = Color3.fromRGB(20, 20, 60)
        if mode == "Slice" then im.SliceCenter = Rect.new(4, 4, 10, 10) end
        if mode == "Tile" then im.TileSize = UDim2.new(0.25, 0, 0.25, 0) end
        im.Parent = s
    end
    local net = Instance.new("ImageLabel")
    net.Name = "NetImage"
    net.Image = NET_IMAGE
    net.Position = UDim2.new(0, 760, 0, 360)
    net.Size = UDim2.new(0, 220, 0, 160)
    net.BackgroundColor3 = Color3.fromRGB(60, 20, 20)
    net.Parent = s
    local rect = Instance.new("ImageLabel")
    rect.Name = "RectImage"
    rect.Image = BUILTIN
    rect.ImageRectOffset = Vector2.new(2, 2)
    rect.ImageRectSize = Vector2.new(10, 10)
    rect.ImageColor3 = Color3.fromRGB(255, 200, 200)
    rect.Position = UDim2.new(0, 990, 0, 360)
    rect.Size = UDim2.new(0, 150, 0, 100)
    rect.BackgroundColor3 = Color3.fromRGB(20, 60, 20)
    rect.Parent = s
    local rot = Instance.new("Frame")
    rot.Name = "Rotated"
    rot.Position = UDim2.new(0, 760, 0, 530)
    rot.Size = UDim2.new(0, 200, 0, 120)
    rot.Rotation = 15
    frameProps(rot, Color3.fromRGB(150, 100, 30), Color3.fromRGB(255, 255, 255), "Outline", 2)
    rot.Parent = s
    local rotText = label(rot, "RotText", "rotated 15", UDim2.new(0, 10, 0, 10), UDim2.new(0, 180, 0, 30), Enum.Font.SourceSansBold, 18)
    rotText.BackgroundTransparency = 1
    rotText.BorderSizePixel = 0
    local clip = Instance.new("Frame")
    clip.Name = "ClipBox"
    clip.Position = UDim2.new(0, 990, 0, 480)
    clip.Size = UDim2.new(0, 150, 0, 100)
    clip.ClipsDescendants = true
    frameProps(clip, Color3.fromRGB(30, 30, 30), Color3.fromRGB(0, 255, 0), "Outline", 2)
    clip.Parent = s
    local over = Instance.new("Frame")
    over.Name = "Overflow"
    over.Position = UDim2.new(0, 100, 0, 60)
    over.Size = UDim2.new(0, 150, 0, 80)
    frameProps(over, Color3.fromRGB(200, 30, 200), Color3.fromRGB(255, 255, 255), "Outline", 1)
    over.Parent = clip
    local back = Instance.new("Frame")
    back.Name = "ZBack"
    back.Position = UDim2.new(0, 330, 0, 640)
    back.Size = UDim2.new(0, 120, 0, 80)
    back.ZIndex = 1
    frameProps(back, Color3.fromRGB(200, 30, 30), Color3.fromRGB(0, 0, 0), "Outline", 1)
    back.Parent = s
    local front = Instance.new("Frame")
    front.Name = "ZFront"
    front.Position = UDim2.new(0, 380, 0, 665)
    front.Size = UDim2.new(0, 120, 0, 80)
    front.ZIndex = 5
    frameProps(front, Color3.fromRGB(30, 200, 30), Color3.fromRGB(0, 0, 0), "Outline", 1)
    front.Parent = s
    local cg = Instance.new("CanvasGroup")
    cg.Name = "GroupDemo"
    cg.Position = UDim2.new(0, 520, 0, 640)
    cg.Size = UDim2.new(0, 200, 0, 90)
    cg.GroupTransparency = 0.5
    cg.GroupColor3 = Color3.fromRGB(255, 150, 150)
    cg.BackgroundColor3 = Color3.fromRGB(50, 50, 50)
    cg.Parent = s
    local cgLabel = label(cg, "GroupText", "faded group", UDim2.new(0, 10, 0, 10), UDim2.new(0, 180, 0, 30), Enum.Font.SourceSansBold, 18)
    cgLabel.BackgroundTransparency = 1
    cgLabel.BorderSizePixel = 0
    local scroll = Instance.new("ScrollingFrame")
    scroll.Name = "ScrollDemo"
    scroll.Position = UDim2.new(0, 10, 0, 720)
    scroll.Size = UDim2.new(0, 300, 0, 200)
    scroll.CanvasSize = UDim2.new(0, 0, 2, 0)
    scroll.CanvasPosition = Vector2.new(0, 150)
    scroll.BackgroundColor3 = Color3.fromRGB(25, 25, 40)
    scroll.Parent = s
    for i = 1, 20 do
        local item = label(scroll, "Item" .. i, "row " .. i, UDim2.new(0, 0, 0, (i - 1) * 30), UDim2.new(1, 0, 0, 30), Enum.Font.SourceSans, 14)
        item.BackgroundTransparency = 1
        item.BorderSizePixel = 0
        item.TextXAlignment = Enum.TextXAlignment.Left
    end
    local view = Instance.new("ViewportFrame")
    view.Name = "ViewDemo"
    view.Position = UDim2.new(0, 330, 0, 720)
    view.Size = UDim2.new(0, 150, 0, 120)
    view.BackgroundColor3 = Color3.fromRGB(80, 40, 120)
    view.Parent = s
    local styled = Instance.new("Frame")
    styled.Name = "StyledFrame"
    styled.Position = UDim2.new(0, 500, 0, 720)
    styled.Size = UDim2.new(0, 150, 0, 80)
    styled.Style = Enum.FrameStyle.RobloxRound
    styled.BackgroundColor3 = Color3.fromRGB(60, 60, 60)
    styled.Parent = s
    local btn = Instance.new("TextButton")
    btn.Name = "DemoButton"
    btn.Text = "Tween me"
    btn.Position = UDim2.new(0, 670, 0, 720)
    btn.Size = UDim2.new(0, 150, 0, 50)
    btn.Font = Enum.Font.SourceSansBold
    btn.TextSize = 18
    btn.BackgroundColor3 = Color3.fromRGB(30, 120, 200)
    btn.TextColor3 = Color3.fromRGB(255, 255, 255)
    btn.Parent = s
    local box = Instance.new("TextBox")
    box.Name = "DemoBox"
    box.Text = ""
    box.PlaceholderText = "Type here..."
    box.Position = UDim2.new(0, 670, 0, 780)
    box.Size = UDim2.new(0, 220, 0, 40)
    box.Font = Enum.Font.SourceSans
    box.TextSize = 16
    box.BackgroundColor3 = Color3.fromRGB(255, 255, 255)
    box.TextColor3 = Color3.fromRGB(0, 0, 0)
    box.Parent = s
    local count = label(s, "MainCount", "main=0", UDim2.new(0, 10, 0, 940), UDim2.new(0, 200, 0, 30), Enum.Font.SourceSansBold, 18)
    count:SetAttribute("Build", mainBuilds)
    count.BackgroundTransparency = 1
    count.BorderSizePixel = 0
    count.TextXAlignment = Enum.TextXAlignment.Left
    local ok = btn:TweenSize(UDim2.new(0, 220, 0, 70), Enum.EasingDirection.Out, Enum.EasingStyle.Quad, 1, false, function(status)
        print("tween-callback", status)
    end)
    print("tween-started", ok)
    s.Parent = pg
end

local function buildKeep(pg)
    keepBuilds = keepBuilds + 1
    local s = Instance.new("ScreenGui")
    s.Name = "DemoKeep"
    s.DisplayOrder = 3
    s.IgnoreGuiInset = false
    s.ResetOnSpawn = false
    local count = Instance.new("TextLabel")
    count.Name = "KeepCount"
    count.Text = "keep=0"
    count.Position = UDim2.new(0, 230, 0, 4)
    count.Size = UDim2.new(0, 200, 0, 30)
    count.Font = Enum.Font.SourceSansBold
    count.TextSize = 18
    count.BackgroundTransparency = 1
    count.BorderSizePixel = 0
    count.TextColor3 = Color3.fromRGB(255, 255, 0)
    count.TextXAlignment = Enum.TextXAlignment.Left
    count:SetAttribute("Build", keepBuilds)
    count.Parent = s
    s.Parent = pg
end

local function buildTop(pg)
    local s = Instance.new("ScreenGui")
    s.Name = "DemoTop"
    s.DisplayOrder = 0
    s.IgnoreGuiInset = true
    local bar = Instance.new("Frame")
    bar.Name = "TopBar"
    bar.Position = UDim2.new(0, 0, 0, 0)
    bar.Size = UDim2.new(1, 0, 0, 36)
    bar.BackgroundColor3 = Color3.fromRGB(120, 20, 120)
    bar.BackgroundTransparency = 0.5
    bar.BorderSizePixel = 0
    bar.Parent = s
    s.Parent = pg
end

local function buildGlobal(pg)
    local s = Instance.new("ScreenGui")
    s.Name = "DemoGlobal"
    s.DisplayOrder = 2
    s.IgnoreGuiInset = false
    s.ZIndexBehavior = Enum.ZIndexBehavior.Global
    local outer = Instance.new("Frame")
    outer.Name = "GOuter"
    outer.Position = UDim2.new(0, 520, 0, 740)
    outer.Size = UDim2.new(0, 120, 0, 90)
    outer.ZIndex = 1
    frameProps(outer, Color3.fromRGB(200, 120, 30), Color3.fromRGB(0, 0, 0), "Outline", 1)
    outer.Parent = s
    local inner = Instance.new("Frame")
    inner.Name = "GInner"
    inner.Position = UDim2.new(0, 60, 0, 45)
    inner.Size = UDim2.new(0, 120, 0, 90)
    inner.ZIndex = 10
    frameProps(inner, Color3.fromRGB(30, 120, 200), Color3.fromRGB(255, 255, 255), "Outline", 1)
    inner.Parent = outer
    local sibling = Instance.new("Frame")
    sibling.Name = "GSibling"
    sibling.Position = UDim2.new(0, 580, 0, 770)
    sibling.Size = UDim2.new(0, 120, 0, 90)
    sibling.ZIndex = 5
    frameProps(sibling, Color3.fromRGB(120, 30, 200), Color3.fromRGB(0, 0, 0), "Outline", 1)
    sibling.Parent = s
    s.Parent = pg
end

local function ensureDemo(player)
    local pg = player:FindFirstChild("PlayerGui")
    if not pg then return end
    if pg:FindFirstChild("DemoTop") == nil then buildTop(pg) end
    if pg:FindFirstChild("DemoGlobal") == nil then buildGlobal(pg) end
    if pg:FindFirstChild("DemoMain") == nil then buildMain(pg) end
    if pg:FindFirstChild("DemoKeep") == nil then buildKeep(pg) end
end

Players.PlayerAdded:Connect(function(player)
    player.CharacterAdded:Connect(function()
        ensureDemo(player)
    end)
end)

local insetA, insetB = GuiService:GetGuiInset()
print("server-inset", insetA.X, insetA.Y, insetB.X, insetB.Y)
ContentProvider:PreloadAsync({NET_IMAGE, BUILTIN}, function(id, status)
    print("server-preload", id, status)
end)
print("server-preload-called")

local mainTick = 0
local keepTick = 0
while true do
    task.wait(1)
    mainTick = mainTick + 1
    keepTick = keepTick + 1
    for _, player in ipairs(Players:GetPlayers()) do
        local pg = player:FindFirstChild("PlayerGui")
        if pg then
            local main = pg:FindFirstChild("DemoMain")
            if main then
                local c = main:FindFirstChild("MainCount")
                if c then c.Text = "main=" .. mainTick .. " b" .. (c:GetAttribute("Build") or 0) end
            end
            local keep = pg:FindFirstChild("DemoKeep")
            if keep then
                local c = keep:FindFirstChild("KeepCount")
                if c then c.Text = "keep=" .. keepTick .. " b" .. (c:GetAttribute("Build") or 0) end
            end
        end
    end
end
