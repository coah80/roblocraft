local Players = game:GetService("Players")
local GuiService = game:GetService("GuiService")
local RunService = game:GetService("RunService")

local player = Players.LocalPlayer
local pg = player:WaitForChild("PlayerGui", 30)
if not pg then
    print("probe-no-playergui")
    return
end
for i = 1, 300 do
    if pg:FindFirstChild("DemoMain") ~= nil then break end
    task.wait(0.2)
end
if pg:FindFirstChild("DemoMain") == nil then
    print("probe-no-demomain")
    return
end
task.wait(2)

local function find(root, className, name)
    for _, d in ipairs(root:GetDescendants()) do
        if d:IsA(className) and d.Name == name then return d end
    end
    return nil
end

local function dump(tag)
    local cam = workspace.CurrentCamera
    local vs = cam.ViewportSize
    print(tag, "viewport", vs.X, vs.Y)
    local a, b = GuiService:GetGuiInset()
    print(tag, "inset", a.X, a.Y, b.X, b.Y)
    local mouse = player:GetMouse()
    print(tag, "mouse", mouse.X, mouse.Y, mouse.ViewSizeX, mouse.ViewSizeY)
    print(tag, "mouseloc", game:GetService("UserInputService"):GetMouseLocation().X, game:GetService("UserInputService"):GetMouseLocation().Y)
    local top = pg:FindFirstChild("DemoTop")
    if top then print(tag, "top-pos", top.AbsolutePosition.X, top.AbsolutePosition.Y, top.AbsoluteSize.X, top.AbsoluteSize.Y) end
    local main = pg:FindFirstChild("DemoMain")
    if main then
        print(tag, "main-pos", main.AbsolutePosition.X, main.AbsolutePosition.Y, main.AbsoluteSize.X, main.AbsoluteSize.Y)
        local anchor = find(main, "Frame", "ProbeAnchor")
        if anchor then print(tag, "anchor", anchor.AbsolutePosition.X, anchor.AbsolutePosition.Y, anchor.AbsoluteSize.X, anchor.AbsoluteSize.Y) end
        local scaled = find(main, "Frame", "ProbeScale")
        if scaled then print(tag, "scale", scaled.AbsolutePosition.X, scaled.AbsolutePosition.Y, scaled.AbsoluteSize.X, scaled.AbsoluteSize.Y) end
        local constr = find(main, "Frame", "ProbeConstraint")
        if constr then print(tag, "constraint", constr.AbsolutePosition.X, constr.AbsolutePosition.Y, constr.AbsoluteSize.X, constr.AbsoluteSize.Y) end
        local scaledT = find(main, "TextLabel", "TextScaledDemo")
        if scaledT then print(tag, "scaled-bounds", scaledT.TextBounds.X, scaledT.TextBounds.Y, scaledT.TextFits) end
        local wrap = find(main, "TextLabel", "WrapDemo")
        if wrap then print(tag, "wrap-bounds", wrap.TextBounds.X, wrap.TextBounds.Y, wrap.TextFits) end
        local rich = find(main, "TextLabel", "RichDemo")
        if rich then print(tag, "rich", rich.TextBounds.X, rich.TextBounds.Y, rich.ContentText) end
        local net = find(main, "ImageLabel", "NetImage")
        if net then print(tag, "netimage", net.IsLoaded) end
        local rect = find(main, "ImageLabel", "RectImage")
        if rect then print(tag, "rectimage", rect.IsLoaded) end
        local scroll = find(main, "ScrollingFrame", "ScrollDemo")
        if scroll then print(tag, "scroll", scroll.AbsoluteWindowSize.X, scroll.AbsoluteWindowSize.Y, scroll.AbsoluteCanvasSize.X, scroll.AbsoluteCanvasSize.Y, scroll.CanvasPosition.X, scroll.CanvasPosition.Y) end
        local mainCount = find(main, "TextLabel", "MainCount")
        if mainCount then print(tag, "maincount", mainCount.Text) end
    end
    local keep = pg:FindFirstChild("DemoKeep")
    if keep then
        local c = find(keep, "TextLabel", "KeepCount")
        if c then print(tag, "keepcount", c.Text) end
    end
    local at = pg:GetGuiObjectsAtPosition(100, 100)
    print(tag, "atpos", #at)
    print(tag, "topbar", pg:GetTopbarTransparency())
end

dump("probe-boot")
local frames = 0
local acc = 0
local conn
conn = RunService.RenderStepped:Connect(function(dt)
    frames = frames + 1
    acc = acc + dt
    if frames >= 300 then
        print("probe-fps", frames / acc)
        conn:Disconnect()
    end
end)
task.wait(30)
dump("probe-late")
local frames2 = 0
local acc2 = 0
local conn2
conn2 = RunService.RenderStepped:Connect(function(dt)
    frames2 = frames2 + 1
    acc2 = acc2 + dt
    if frames2 >= 600 then
        print("probe-fps2", frames2 / acc2)
        conn2:Disconnect()
    end
end)
player.CharacterAdded:Connect(function()
    task.wait(4)
    dump("probe-respawn")
end)
