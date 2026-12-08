local part = Instance.new("Part")
part.Size = Vector3.new(4, 8, 0.4)
part.CFrame = CFrame.new(0, 6, 0)
part.Anchored = false
part.Parent = workspace

local hinge = Instance.new("Part")
hinge.Size = Vector3.new(0.4, 8, 0.4)
hinge.CFrame = CFrame.new(-2, 6, 0)
hinge.Anchored = true
hinge.Parent = workspace

local a0 = Instance.new("Attachment")
a0.Parent = hinge
local a1 = Instance.new("Attachment")
a1.Parent = part

local prism = Instance.new("PrismaticConstraint")
prism.Attachment0 = a0
prism.Attachment1 = a1
prism.ActuatorType = Enum.ActuatorType.Servo
prism.TargetPosition = 3
prism.Speed = 2
prism.ServoMaxForce = 5000
prism.LimitsEnabled = true
prism.LowerLimit = 0
prism.UpperLimit = 4
prism.Parent = hinge

local rigidA = Instance.new("Attachment")
rigidA.Parent = hinge
local rigidB = Instance.new("Attachment")
rigidB.Parent = part
local rigid = Instance.new("RigidConstraint")
rigid.Attachment0 = rigidA
rigid.Attachment1 = rigidB
rigid.Enabled = false
rigid.Parent = hinge

local torsion = Instance.new("TorsionSpringConstraint")
torsion.Attachment0 = a0
torsion.Attachment1 = a1
torsion.LimitsEnabled = false
torsion.Parent = hinge

local cylA = Instance.new("Attachment")
cylA.Parent = hinge
local cylB = Instance.new("Attachment")
cylB.Parent = part
local cyl = Instance.new("CylindricalConstraint")
cyl.Attachment0 = cylA
cyl.Attachment1 = cylB
cyl.InclinationAngle = 0
cyl.Parent = hinge

print("prismatic", prism.CurrentPosition, prism.Active)
print("torsion", torsion.Stiffness, torsion.Damping, torsion.MaxTorque, torsion.LimitsEnabled)
print("cylindrical", cyl.InclinationAngle, cyl.CurrentAngle)
print("bodyposition", Instance.new("BodyPosition").maxForce)
