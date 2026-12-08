local Players = game:GetService("Players")
local GuiService = game:GetService("GuiService")
local UserInputService = game:GetService("UserInputService")
local player = Players.LocalPlayer
local pg = player:WaitForChild("PlayerGui", 30)
local s = Instance.new("ScreenGui")
s.Name = "DemoInput"
s.DisplayOrder = 10
s.IgnoreGuiInset = false
s.ZIndexBehavior = Enum.ZIndexBehavior.Sibling
local ev = Instance.new("TextButton")
ev.Name = "BtnEvents"
ev.Text = "events"
ev.Position = UDim2.new(0, 20, 0, 60)
ev.Size = UDim2.new(0, 220, 0, 50)
ev.Font = Enum.Font.SourceSansBold
ev.TextSize = 18
ev.BackgroundColor3 = Color3.fromRGB(30, 120, 200)
ev.TextColor3 = Color3.fromRGB(255, 255, 255)
ev.Parent = s
ev.InputBegan:Connect(function(input)
    print("ev-inputbegan", input.UserInputType.Name, input.UserInputState.Name)
end)
ev.InputChanged:Connect(function(input)
    print("ev-inputchanged", input.UserInputType.Name)
end)
ev.InputEnded:Connect(function(input)
    print("ev-inputended", input.UserInputType.Name)
end)
ev.MouseEnter:Connect(function(x, y)
    print("ev-enter", x, y)
end)
ev.MouseLeave:Connect(function(x, y)
    print("ev-leave", x, y)
end)
ev.MouseMoved:Connect(function(x, y)
    print("ev-moved", x, y)
end)
ev.MouseWheelForward:Connect(function(x, y)
    print("ev-wheel-fwd", x, y)
end)
ev.MouseWheelBackward:Connect(function(x, y)
    print("ev-wheel-back", x, y)
end)
ev.Activated:Connect(function(input, count)
    print("ev-activated", count)
end)
ev.MouseButton1Click:Connect(function()
    print("ev-click1")
end)
ev.MouseButton1Down:Connect(function(x, y)
    print("ev-down1", x, y)
end)
ev.MouseButton1Up:Connect(function(x, y)
    print("ev-up1", x, y)
end)
ev.MouseButton2Click:Connect(function()
    print("ev-click2")
end)
ev.MouseButton2Down:Connect(function(x, y)
    print("ev-down2", x, y)
end)
ev.MouseButton2Up:Connect(function(x, y)
    print("ev-up2", x, y)
end)
local auto = Instance.new("TextButton")
auto.Name = "BtnAuto"
auto.Text = "auto"
auto.Position = UDim2.new(0, 20, 0, 120)
auto.Size = UDim2.new(0, 105, 0, 40)
auto.Font = Enum.Font.SourceSansBold
auto.TextSize = 16
auto.BackgroundColor3 = Color3.fromRGB(60, 180, 80)
auto.TextColor3 = Color3.fromRGB(255, 255, 255)
auto.AutoButtonColor = true
auto.Parent = s
local noauto = Instance.new("TextButton")
noauto.Name = "BtnNoAuto"
noauto.Text = "noauto"
noauto.Position = UDim2.new(0, 135, 0, 120)
noauto.Size = UDim2.new(0, 105, 0, 40)
noauto.Font = Enum.Font.SourceSansBold
noauto.TextSize = 16
noauto.BackgroundColor3 = Color3.fromRGB(60, 180, 80)
noauto.TextColor3 = Color3.fromRGB(255, 255, 255)
noauto.AutoButtonColor = false
noauto.Parent = s
local img = Instance.new("ImageButton")
img.Name = "ImgBtn"
img.Position = UDim2.new(0, 20, 0, 170)
img.Size = UDim2.new(0, 120, 0, 80)
img.Image = "rbxasset://textures/ui/settings/scroll/scroll-top.png"
img.HoverImage = "rbxassetid://7074764"
img.PressedImage = ""
img.BackgroundColor3 = Color3.fromRGB(40, 40, 40)
img.Parent = s
img.Activated:Connect(function(input, count)
    print("img-activated", count)
end)
local modal = Instance.new("TextButton")
modal.Name = "BtnModal"
modal.Text = "modal"
modal.Position = UDim2.new(0, 150, 0, 170)
modal.Size = UDim2.new(0, 90, 0, 40)
modal.Font = Enum.Font.SourceSansBold
modal.TextSize = 16
modal.BackgroundColor3 = Color3.fromRGB(200, 60, 60)
modal.TextColor3 = Color3.fromRGB(255, 255, 255)
modal.Modal = true
modal.Parent = s
modal.Activated:Connect(function(input, count)
    print("modal-activated", count)
end)
local scroll = Instance.new("ScrollingFrame")
scroll.Name = "ScrollList"
scroll.Position = UDim2.new(0, 260, 0, 60)
scroll.Size = UDim2.new(0, 260, 0, 190)
scroll.CanvasSize = UDim2.new(0, 0, 0, 600)
scroll.ScrollBarThickness = 12
scroll.BackgroundColor3 = Color3.fromRGB(25, 25, 40)
scroll.Parent = s
for i = 1, 20 do
    local item = Instance.new("TextLabel")
    item.Name = "Row" .. i
    item.Text = "row " .. i
    item.Position = UDim2.new(0, 0, 0, (i - 1) * 30)
    item.Size = UDim2.new(1, 0, 0, 30)
    item.Font = Enum.Font.SourceSans
    item.TextSize = 14
    item.BackgroundTransparency = 1
    item.BorderSizePixel = 0
    item.TextXAlignment = Enum.TextXAlignment.Left
    item.Parent = scroll
end
scroll:GetPropertyChangedSignal("CanvasPosition"):Connect(function()
    local p = scroll.CanvasPosition
    print("scroll-pos", p.X, p.Y)
end)
local box = Instance.new("TextBox")
box.Name = "BoxForm"
box.Text = ""
box.PlaceholderText = "Type here..."
box.Position = UDim2.new(0, 20, 0, 260)
box.Size = UDim2.new(0, 220, 0, 40)
box.Font = Enum.Font.SourceSans
box.TextSize = 16
box.BackgroundColor3 = Color3.fromRGB(255, 255, 255)
box.TextColor3 = Color3.fromRGB(0, 0, 0)
box.ClearTextOnFocus = true
box.Parent = s
box.Focused:Connect(function()
    print("box-focused")
end)
box.FocusLost:Connect(function(enter, input)
    print("box-focuslost", enter)
end)
box:GetPropertyChangedSignal("Text"):Connect(function()
    print("box-text", box.Text)
end)
local submit = Instance.new("TextButton")
submit.Name = "BtnSubmit"
submit.Text = "submit"
submit.Position = UDim2.new(0, 20, 0, 310)
submit.Size = UDim2.new(0, 100, 0, 36)
submit.Font = Enum.Font.SourceSansBold
submit.TextSize = 16
submit.BackgroundColor3 = Color3.fromRGB(30, 120, 200)
submit.TextColor3 = Color3.fromRGB(255, 255, 255)
submit.Parent = s
submit.Activated:Connect(function(input, count)
    print("submit", box.Text)
end)
local multi = Instance.new("TextBox")
multi.Name = "BoxMulti"
multi.Text = "line1\nline2"
multi.MultiLine = true
multi.Position = UDim2.new(0, 130, 0, 310)
multi.Size = UDim2.new(0, 150, 0, 60)
multi.Font = Enum.Font.SourceSans
multi.TextSize = 14
multi.BackgroundColor3 = Color3.fromRGB(255, 255, 255)
multi.TextColor3 = Color3.fromRGB(0, 0, 0)
multi.Parent = s
local win = Instance.new("Frame")
win.Name = "DragWin"
win.Position = UDim2.new(0, 540, 0, 60)
win.Size = UDim2.new(0, 220, 0, 140)
win.Active = true
win.Draggable = true
win.BackgroundColor3 = Color3.fromRGB(50, 50, 70)
win.BorderSizePixel = 1
win.Parent = s
local title = Instance.new("TextLabel")
title.Name = "DragTitle"
title.Text = "drag me"
title.Position = UDim2.new(0, 0, 0, 0)
title.Size = UDim2.new(1, 0, 0, 28)
title.Font = Enum.Font.SourceSansBold
title.TextSize = 16
title.BackgroundTransparency = 1
title.BorderSizePixel = 0
title.TextColor3 = Color3.fromRGB(255, 255, 255)
title.Parent = win
win.DragBegin:Connect(function(pos)
    print("drag-begin", pos.X.Scale, pos.X.Offset, pos.Y.Scale, pos.Y.Offset)
end)
win.DragStopped:Connect(function(x, y)
    print("drag-stopped", x, y)
end)
UserInputService.InputBegan:Connect(function(input, processed)
    if input.UserInputType == Enum.UserInputType.MouseButton1 then
        print("uis-began", processed)
    end
end)
UserInputService.TextBoxFocused:Connect(function(tb)
    print("uis-boxfocused", tb.Name)
end)
UserInputService.TextBoxFocusReleased:Connect(function(tb)
    print("uis-boxreleased", tb.Name)
end)
local at = pg:GetGuiObjectsAtPosition(30, 30)
print("atpos", #at)
for _, o in ipairs(at) do
    print("atpos-item", o.ClassName, o.Name)
end
local insetA, insetB = GuiService:GetGuiInset()
print("gui-inset", insetA.X, insetA.Y, insetB.X, insetB.Y)
s.Parent = pg
