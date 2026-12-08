local Players = game:GetService("Players")
local player = Players.LocalPlayer
local pg = player:WaitForChild("PlayerGui", 30)
if not pg then
    print("layout-probe-no-playergui")
    return
end
for i = 1, 300 do
    if pg:FindFirstChild("LayoutDemo") ~= nil then break end
    task.wait(0.2)
end
local s = pg:FindFirstChild("LayoutDemo")
if s == nil then
    print("layout-probe-no-demo")
    return
end
task.wait(2)

local list = s:FindFirstChild("ListPanel")
if list then
    local ll = list:FindFirstChildOfClass("UIListLayout")
    local i1 = list:FindFirstChild("ListItem1")
    local i2 = list:FindFirstChild("ListItem2")
    print("probe-list", i1.AbsolutePosition.Y, i2.AbsolutePosition.Y, ll.AbsoluteContentSize.X, ll.AbsoluteContentSize.Y)
end
local grid = s:FindFirstChild("GridInv")
if grid then
    local gl = grid:FindFirstChildOfClass("UIGridLayout")
    local c1 = grid:FindFirstChild("Cell1")
    local c6 = grid:FindFirstChild("Cell6")
    print("probe-grid", c1.AbsolutePosition.X, c1.AbsoluteSize.X, c6.AbsolutePosition.X, c6.AbsolutePosition.Y, gl.AbsoluteCellSize.X, gl.AbsoluteCellSize.Y, gl.AbsoluteCellCount.X, gl.AbsoluteCellCount.Y, gl.AbsoluteContentSize.X, gl.AbsoluteContentSize.Y)
end
local pages = s:FindFirstChild("Pages")
if pages then
    local pl = pages:FindFirstChildOfClass("UIPageLayout")
    print("probe-page", pl.CurrentPage and pl.CurrentPage.Name or "nil")
    pl:Next()
    task.wait(1)
    print("probe-page-next", pl.CurrentPage and pl.CurrentPage.Name or "nil")
    pl:JumpToIndex(0)
    task.wait(1)
    print("probe-page-jump", pl.CurrentPage and pl.CurrentPage.Name or "nil")
end
local aspect = s:FindFirstChild("AspectBox")
if aspect then print("probe-aspect", aspect.AbsoluteSize.X, aspect.AbsoluteSize.Y) end
local scaled = s:FindFirstChild("ScaledPanel")
if scaled then print("probe-scale", scaled.AbsoluteSize.X, scaled.AbsoluteSize.Y) end
local auto = s:FindFirstChild("AutoLabel")
if auto then print("probe-auto", auto.AbsoluteSize.X, auto.AbsoluteSize.Y) end
local scroll = s:FindFirstChild("AutoScroll")
if scroll then
    local sf = scroll:FindFirstChildOfClass("ScrollingFrame")
    print("probe-autocanvas", sf.AbsoluteCanvasSize.X, sf.AbsoluteCanvasSize.Y)
end
print("layout-probe-done")
