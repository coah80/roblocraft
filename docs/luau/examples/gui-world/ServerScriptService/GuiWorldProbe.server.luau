local b = Instance.new("BillboardGui")
print("probe-billboard-defaults",
    b.Enabled, b.AlwaysOnTop, b.Active, b.Brightness, b.ClipsDescendants,
    b.LightInfluence, b.MaxDistance, b.CurrentDistance,
    b.Size.X.Scale, b.Size.X.Offset, b.Size.Y.Scale, b.Size.Y.Offset,
    b.SizeOffset.X, b.SizeOffset.Y,
    b.StudsOffset.X, b.StudsOffset.Y, b.StudsOffset.Z,
    b.StudsOffsetWorldSpace.X, b.StudsOffsetWorldSpace.Y, b.StudsOffsetWorldSpace.Z,
    b.ExtentsOffset.X, b.ExtentsOffset.Y, b.ExtentsOffset.Z,
    b.ExtentsOffsetWorldSpace.X, b.ExtentsOffsetWorldSpace.Y, b.ExtentsOffsetWorldSpace.Z,
    b.DistanceLowerLimit, b.DistanceUpperLimit, b.DistanceStep,
    b.PlayerToHideFrom, b.ZIndexBehavior)

local s = Instance.new("SurfaceGui")
print("probe-surface-defaults",
    s.Enabled, s.AlwaysOnTop, s.Active, s.Brightness, s.ClipsDescendants,
    s.LightInfluence, s.ZOffset, s.Face.Name,
    tostring(s.SizingMode), s.PixelsPerStud,
    s.CanvasSize.X, s.CanvasSize.Y, s.MaxDistance, s.ToolPunchThroughDistance)

local StarterGui = game:GetService("StarterGui")
print("probe-coregui-enabled",
    StarterGui:GetCoreGuiEnabled(Enum.CoreGuiType.PlayerList),
    StarterGui:GetCoreGuiEnabled(Enum.CoreGuiType.Health),
    StarterGui:GetCoreGuiEnabled(Enum.CoreGuiType.Backpack),
    StarterGui:GetCoreGuiEnabled(Enum.CoreGuiType.Chat),
    StarterGui:GetCoreGuiEnabled(Enum.CoreGuiType.EmotesMenu))
local ok, err = pcall(function() StarterGui:SetCore("NotARealCoreKey", true) end)
print("probe-setcore-error", ok, err)
print("probe-getcore", StarterGui:GetCore("TopbarEnabled"), StarterGui:GetCore("ChatActive"), StarterGui:GetCore("AvatarContextMenuEnabled"))
StarterGui:SetCoreGuiEnabled(Enum.CoreGuiType.PlayerList, false)
print("probe-coregui-after", StarterGui:GetCoreGuiEnabled(Enum.CoreGuiType.PlayerList))
print("gui-world-probe-done")
