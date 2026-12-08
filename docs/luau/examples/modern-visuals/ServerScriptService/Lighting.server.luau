local lighting = game:GetService("Lighting")
lighting.ClockTime = 17
lighting.Brightness = 2
lighting.Ambient = Color3.fromRGB(80, 70, 100)
Instance.new("Sky", lighting)
local atmosphere = Instance.new("Atmosphere", lighting)
atmosphere.Density = 0.3
atmosphere.Haze = 1
local clouds = Instance.new("Clouds", workspace.Terrain)
clouds.Cover = 0.6
local effects = {}
for _, name in {"BloomEffect", "BlurEffect", "ColorCorrectionEffect", "SunRaysEffect", "DepthOfFieldEffect", "ColorGradingEffect"} do
    local effect = Instance.new(name, lighting)
    effect.Enabled = false
    table.insert(effects, effect)
end
effects[3].TintColor = Color3.fromRGB(210, 230, 255)
effects[3].Saturation = -0.4
effects[5].FocusDistance = 20
effects[5].InFocusRadius = 8
task.spawn(function()
    while true do
        for _, effect in effects do
            effect.Enabled = true
            print("M3 lighting", effect.ClassName)
            task.wait(3)
            effect.Enabled = false
        end
    end
end)
