local AssetService = game:GetService("AssetService")

local mesh = AssetService:CreateEditableMesh()
local a = mesh:AddVertex(Vector3.new(0, 0, 0))
local b = mesh:AddVertex(Vector3.new(4, 0, 0))
local c = mesh:AddVertex(Vector3.new(0, 3, 0))
local uv = mesh:AddUV(Vector2.new(0, 0))
local color = mesh:AddColor(Color3.new(0.2, 0.7, 0.4), 1)
local face = mesh:AddTriangle(a, b, c)
mesh:SetFaceUVs(face, {uv, uv, uv})
mesh:SetFaceColors(face, {color, color, color})

local part = AssetService:CreateMeshPartAsync(Content.fromObject(mesh), {
	CollisionFidelity = Enum.CollisionFidelity.Box,
})
part.Name = "EditableMesh"
part.Anchored = true
part.CFrame = CFrame.new(0, 5, 0)
part.Parent = workspace
print("editable mesh", part.Size)
