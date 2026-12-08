local ws = game:GetService("Workspace")
local RunService = game:GetService("RunService")
local Players = game:GetService("Players")

local origin = Vector3.new(0, 4, 0)
local function part(size, cf, anchored, name)
	local p = Instance.new("Part")
	p.Size = size
	p.CFrame = cf
	p.Anchored = anchored
	p.CanCollide = not anchored
	p.Name = name
	p.Parent = ws
	return p
end

local checks = {}
local function mark(name, ok, detail)
	checks[name] = ok
	print("E_CHECK", name, ok and "PASS" or "FAIL", detail or "")
end

local base = part(Vector3.new(40, 1, 60), CFrame.new(origin.x, origin.y - 1, origin.z), true, "E_Base")
base.CanCollide = true

local wa = part(Vector3.new(2, 2, 2), CFrame.new(origin.x - 15, origin.y + 6, origin.z), false, "E_WeldA")
local wb = part(Vector3.new(1, 1, 2), CFrame.new(origin.x - 15, origin.y + 7.5, origin.z), false, "E_WeldB")
local weld = Instance.new("Weld")
weld.Part0 = wa
weld.Part1 = wb
weld.C0 = CFrame.new(0, -1.5, 0)
weld.Parent = wa

local ca = part(Vector3.new(2, 2, 2), CFrame.new(origin.x - 10, origin.y + 5, origin.z), false, "E_WcA")
local cb = part(Vector3.new(1, 1, 1), CFrame.new(origin.x - 10, origin.y + 7.5, origin.z), false, "E_WcB")
local wc = Instance.new("WeldConstraint")
wc.Part0 = ca
wc.Part1 = cb
wc.Parent = ca

local m0 = part(Vector3.new(2, 2, 2), CFrame.new(origin.x - 5, origin.y + 4, origin.z), true, "E_M0")
local m1 = part(Vector3.new(1, 1, 1), CFrame.new(origin.x - 5, origin.y + 6, origin.z), false, "E_M1")
local motor6 = Instance.new("Motor6D")
motor6.Part0 = m0
motor6.Part1 = m1
motor6.C1 = CFrame.new(0, 2, 0)
motor6.Parent = m0

local axle = part(Vector3.new(1, 2, 1), CFrame.new(origin.x, origin.y + 4, origin.z), true, "E_Axle")
local wheel = part(Vector3.new(2, 2, 0.5), CFrame.new(origin.x, origin.y + 4, origin.z + 2), false, "E_Wheel")
local wheelA = Instance.new("Attachment")
wheelA.Parent = axle
wheelA.WorldCFrame = CFrame.new(axle.CFrame.p)
local wheelB = Instance.new("Attachment")
wheelB.Parent = wheel
wheelB.WorldCFrame = CFrame.new(wheel.CFrame.p)
local hinge = Instance.new("HingeConstraint")
hinge.Attachment0 = wheelA
hinge.Attachment1 = wheelB
hinge.ActuatorType = Enum.ActuatorType.Motor
hinge.AngularVelocity = 3
hinge.MotorMaxTorque = 1e8
hinge.Parent = axle

local servoBase = part(Vector3.new(1, 2, 1), CFrame.new(origin.x + 5, origin.y + 4, origin.z), true, "E_ServoBase")
local door = part(Vector3.new(0.5, 2, 2), CFrame.new(origin.x + 5, origin.y + 4, origin.z + 1.5), false, "E_Door")
local sa = Instance.new("Attachment")
sa.Parent = servoBase
sa.WorldCFrame = CFrame.new(servoBase.CFrame.p)
local sb = Instance.new("Attachment")
sb.Parent = door
sb.WorldCFrame = CFrame.new(servoBase.CFrame.p)
local servo = Instance.new("HingeConstraint")
servo.Attachment0 = sa
servo.Attachment1 = sb
servo.ActuatorType = Enum.ActuatorType.Servo
servo.TargetAngle = 90
servo.AngularSpeed = 2
servo.Parent = servoBase

local ropeAnchor = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 10, origin.y + 8, origin.z), true, "E_RopeAnchor")
local bob = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 10, origin.y + 4, origin.z), false, "E_RopeBob")
local ra = Instance.new("Attachment")
ra.Parent = ropeAnchor
local rb = Instance.new("Attachment")
rb.Parent = bob
local rope = Instance.new("RopeConstraint")
rope.Attachment0 = ra
rope.Attachment1 = rb
rope.Length = 5
rope.Visible = true
rope.Parent = ropeAnchor

local spA = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 15, origin.y + 6, origin.z), true, "E_SpA")
local spB = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 15, origin.y + 2, origin.z), false, "E_SpB")
local spa = Instance.new("Attachment")
spa.Parent = spA
local spb = Instance.new("Attachment")
spb.Parent = spB
local spring = Instance.new("SpringConstraint")
spring.Attachment0 = spa
spring.Attachment1 = spb
spring.FreeLength = 4
spring.Stiffness = 5000
spring.Visible = true
spring.Parent = spA

local rodA = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 20, origin.y + 7, origin.z), true, "E_RodA")
local rodB = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 20, origin.y + 4, origin.z), false, "E_RodB")
local rda = Instance.new("Attachment")
rda.Parent = rodA
local rdb = Instance.new("Attachment")
rdb.Parent = rodB
local rod = Instance.new("RodConstraint")
rod.Attachment0 = rda
rod.Attachment1 = rdb
rod.Length = 3
rod.Visible = true
rod.Parent = rodA

local bsA = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 25, origin.y + 7, origin.z), true, "E_BsA")
local bsB = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 25, origin.y + 5.5, origin.z), false, "E_BsB")
local bsa = Instance.new("Attachment")
bsa.Parent = bsA
local bsb = Instance.new("Attachment")
bsb.Parent = bsB
local ball = Instance.new("BallSocketConstraint")
ball.Attachment0 = bsa
ball.Attachment1 = bsb
ball.Visible = true
ball.Parent = bsA

local prisBase = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 30, origin.y + 5, origin.z), true, "E_PrisBase")
local slider = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 30, origin.y + 5, origin.z), false, "E_Slider")
local pra = Instance.new("Attachment")
pra.Parent = prisBase
pra.Axis = Vector3.new(0, 0, 1)
local prb = Instance.new("Attachment")
prb.Parent = slider
prb.Axis = Vector3.new(0, 0, 1)
local pris = Instance.new("PrismaticConstraint")
pris.Attachment0 = pra
pris.Attachment1 = prb
pris.ActuatorType = Enum.ActuatorType.Motor
pris.Velocity = 2
pris.MotorMaxForce = 1e7
pris.Parent = prisBase

local ap = part(Vector3.new(1, 1, 1), CFrame.new(origin.x - 25, origin.y + 14, origin.z - 10), false, "E_AlignP")
local apAtt = Instance.new("Attachment")
apAtt.Parent = ap
local align = Instance.new("AlignPosition")
align.Mode = Enum.PositionAlignmentMode.OneAttachment
align.Attachment0 = apAtt
align.Position = Vector3.new(origin.x - 25, origin.y + 10, origin.z - 14)
align.MaxForce = 1e8
align.Responsiveness = 20
align.Parent = ap
local ao = Instance.new("AlignOrientation")
ao.Mode = Enum.OrientationAlignmentMode.OneAttachment
ao.Attachment0 = apAtt
ao.CFrame = CFrame.new(0, 0, 0) * CFrame.Angles(0, math.rad(45), 0)
ao.MaxTorque = 1e7
ao.Responsiveness = 15
ao.Parent = ap

local lv = part(Vector3.new(2, 1, 2), CFrame.new(origin.x - 20, origin.y + 30, origin.z - 30), false, "E_LinVel")
local lvAtt = Instance.new("Attachment")
lvAtt.Parent = lv
local lin = Instance.new("LinearVelocity")
lin.Attachment0 = lvAtt
lin.VectorVelocity = Vector3.new(4, 0, 0)
lin.MaxForce = 1e8
lin.RelativeTo = Enum.ActuatorRelativeTo.World
lin.Parent = lv

local av = part(Vector3.new(1, 1, 1), CFrame.new(origin.x - 15, origin.y + 14, origin.z - 10), false, "E_AngVel")
local avAtt = Instance.new("Attachment")
avAtt.Parent = av
local ang = Instance.new("AngularVelocity")
ang.Attachment0 = avAtt
ang.AngularVelocity = Vector3.new(0, 4, 0)
ang.MaxTorque = 1e8
ang.RelativeTo = Enum.ActuatorRelativeTo.World
ang.Parent = av
local avRot0 = av.CFrame

local vf = part(Vector3.new(1, 1, 1), CFrame.new(origin.x - 10, origin.y + 5, origin.z - 10), false, "E_VecForce")
local vfAtt = Instance.new("Attachment")
vfAtt.Parent = vf
local vfRoot = part(Vector3.new(1, 1, 1), CFrame.new(origin.x - 10, origin.y + 14, origin.z - 10), true, "E_VfRoot")
vfRoot.Transparency = 1
vfRoot.CanCollide = false
local vfAttB = Instance.new("Attachment")
vfAttB.Parent = vfRoot
vfAttB.Axis = Vector3.new(0, 1, 0)
local vec = Instance.new("VectorForce")
vec.Attachment0 = vfAtt
vec.Force = Vector3.new(0, vf:GetMass() * 196.2 * 1.2, 0)
vec.RelativeTo = Enum.ActuatorRelativeTo.Attachment0
vec.Parent = vf

local tq = part(Vector3.new(1, 1, 1), CFrame.new(origin.x - 5, origin.y + 14, origin.z - 10), false, "E_Torque")
local tqAtt = Instance.new("Attachment")
tqAtt.Parent = tq
local torque = Instance.new("Torque")
torque.Attachment0 = tqAtt
torque.Torque = Vector3.new(0, 20000, 0)
torque.RelativeTo = Enum.ActuatorRelativeTo.World
torque.Parent = tq

local lfA = part(Vector3.new(1, 1, 1), CFrame.new(origin.x, origin.y + 14, origin.z - 10), true, "E_LfA")
local lfB = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 4, origin.y + 14, origin.z - 10), false, "E_LfB")
local lfa = Instance.new("Attachment")
lfa.Parent = lfA
local lfb = Instance.new("Attachment")
lfb.Parent = lfB
local lineForce = Instance.new("LineForce")
lineForce.Attachment0 = lfb
lineForce.Attachment1 = lfa
lineForce.Magnitude = lfB:GetMass() * 300
lineForce.MaxForce = 1e7
lineForce.Parent = lfA

local nca = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 5, origin.y + 14, origin.z - 10), false, "E_NcA")
local ncb = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 5, origin.y + 7.9, origin.z - 10), false, "E_NcB")
local nc = Instance.new("NoCollisionConstraint")
nc.Part0 = nca
nc.Part1 = ncb
nc.Parent = nca

local bv = part(Vector3.new(1, 1, 1), CFrame.new(origin.x - 30, origin.y + 16, origin.z), false, "E_Bv")
local bodyVel = Instance.new("BodyVelocity")
bodyVel.Velocity = Vector3.new(0, 30, 0)
bodyVel.MaxForce = Vector3.new(0, 1e7, 0)
bodyVel.Parent = bv

local bp2 = part(Vector3.new(1, 1, 1), CFrame.new(origin.x - 35, origin.y + 16, origin.z), false, "E_Bp")
local bodyPos = Instance.new("BodyPosition")
bodyPos.Position = Vector3.new(origin.x - 35, origin.y + 12, origin.z)
bodyPos.MaxForce = Vector3.new(1e7, 1e7, 1e7)
bodyPos.Parent = bp2

local bg = part(Vector3.new(1, 1, 1), CFrame.new(origin.x - 80, origin.y + 30, origin.z + 60), false, "E_Bg")
bg.CFrame = CFrame.new(bg.CFrame.p) * CFrame.Angles(0, 0, math.rad(40))
local bodyGyro = Instance.new("BodyGyro")
bodyGyro.CFrame = CFrame.new(bg.CFrame.p)
bodyGyro.MaxTorque = Vector3.new(1e7, 1e7, 1e7)
bodyGyro.P = 8000
bodyGyro.Parent = bg

local bf = part(Vector3.new(1, 1, 1), CFrame.new(origin.x - 45, origin.y + 16, origin.z), false, "E_Bf")
local bodyForce = Instance.new("BodyForce")
bodyForce.Force = Vector3.new(0, bf:GetMass() * 196.2 * 2, 0)
bodyForce.Parent = bf

local bt = part(Vector3.new(1, 1, 1), CFrame.new(origin.x - 50, origin.y + 16, origin.z), false, "E_Bt")
local bodyThrust = Instance.new("BodyThrust")
bodyThrust.Force = Vector3.new(0, bt:GetMass() * 196.2 * 2, 0)
bodyThrust.Location = Vector3.new(0.5, 0, 0)
bodyThrust.Parent = bt

local bav = part(Vector3.new(1, 1, 1), CFrame.new(origin.x - 55, origin.y + 16, origin.z), false, "E_Bav")
local bodyAngVel = Instance.new("BodyAngularVelocity")
bodyAngVel.AngularVelocity = Vector3.new(0, 6, 0)
bodyAngVel.MaxTorque = Vector3.new(1e7, 1e7, 1e7)
bodyAngVel.Parent = bav

local rocket = part(Vector3.new(1, 1, 1), CFrame.new(origin.x - 60, origin.y + 4, origin.z), false, "E_Rocket")
local rocketTarget = part(Vector3.new(1, 4, 1), CFrame.new(origin.x - 60, origin.y + 10, origin.z - 10), true, "E_RocketTarget")
rocketTarget.Transparency = 1
rocketTarget.CanCollide = false
local prop = Instance.new("RocketPropulsion")
prop.Target = rocketTarget
prop.MaxSpeed = 16
prop.MaxThrust = 1e6
prop.Parent = rocket
prop.ReachedTarget:Connect(function() print("E_ROCKET_REACHED") end)
task.delay(2, function() prop:Fire() end)

local mlAnchor = part(Vector3.new(2, 2, 2), CFrame.new(origin.x - 70, origin.y + 4, origin.z), false, "E_MlAnchor")
local massless = part(Vector3.new(8, 1, 8), CFrame.new(origin.x - 70, origin.y + 5.5, origin.z), false, "E_Massless")
massless.Massless = true
local mlw = Instance.new("Weld")
mlw.Part0 = mlAnchor
mlw.Part1 = massless
mlw.Parent = mlAnchor

local surfA = part(Vector3.new(4, 1, 4), CFrame.new(origin.x - 80, origin.y + 4, origin.z), true, "E_SurfA")
surfA.TopSurface = Enum.SurfaceType.Weld
local surfB = part(Vector3.new(2, 2, 2), CFrame.new(origin.x - 80, origin.y + 5.5, origin.z), false, "E_SurfB")
surfB.BottomSurface = Enum.SurfaceType.Weld
local model = Instance.new("Model")
model.Parent = ws
surfB.Parent = model
task.defer(function()
	model:MakeJoints()
	task.wait(0.2)
	local joints = surfB:GetJoints()
	mark("make_joints", #joints > 0, "count=" .. #joints)
	model:BreakJoints()
	task.wait(0.2)
	mark("break_joints", #surfB:GetJoints() == 0, "count=" .. #surfB:GetJoints())
end)

local startC0, startC1 = weld.C0, weld.C1
local relStart = wb.CFrame:Inverse() * wa.CFrame
local wcRel = cb.CFrame:Inverse() * ca.CFrame
local wheelAngle0 = wheel.CFrame
local sliderZ0 = slider.Position.Z
local bvPos0 = bv.Position.Y
local bpPos0 = bp2.Position.Y
local bfPos0 = bf.Position.Y
local bgRot0 = bg.CFrame
local bavRot0 = bav.CFrame
local apPos0 = ap.Position
local lfDist0 = (lfB.Position - lfA.Position).Magnitude
local com = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 35, origin.y + 4, origin.z), false, "E_Com")
local comB = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 35, origin.y + 5.5, origin.z), false, "E_ComB")
local comW = Instance.new("Weld")
comW.Part0 = com
comW.Part1 = comB
comW.Parent = com

local expA = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 45, origin.y + 4, origin.z), false, "E_ExpA")
local expB = part(Vector3.new(1, 1, 1), CFrame.new(origin.x + 45, origin.y + 5.5, origin.z), false, "E_ExpB")
local expW = Instance.new("Weld")
expW.Part0 = expA
expW.Part1 = expB
expW.Parent = expA
task.delay(1, function()
	local ex = Instance.new("Explosion")
	ex.Position = expA.Position
	ex.BlastRadius = 6
	ex.BlastPressure = 0
	ex.ExplosionType = Enum.ExplosionType.NoCraters
	ex.Parent = ws
end)

task.delay(5, function()
	mark("weld_holds", (wb.Position - wa.Position).Magnitude < 3.2 and (wb.Position - wa.Position).Magnitude > 1.2, tostring(wb.Position - wa.Position))
	local wcr = cb.CFrame:Inverse() * ca.CFrame
	mark("weldconstraint", (wcr.Position - wcRel.Position).Magnitude < 0.05, tostring((wcr.Position - wcRel.Position).Magnitude))
	local wheelMoved = (wheel.CFrame.p - wheelAngle0.p).Magnitude > 0.2 or math.abs(wheel.CFrame:ToEulerAnglesXYZ()) > 0.1
	mark("hinge_motor", wheelMoved, tostring(wheel.CFrame:ToEulerAnglesXYZ()))
	mark("prismatic_motor", math.abs(slider.Position.Z - sliderZ0) > 0.4, tostring(slider.Position.Z - sliderZ0))
	mark("rope_pendulum", (bob.Position - ropeAnchor.Position).Magnitude <= 5.6, tostring((bob.Position - ropeAnchor.Position).Magnitude))
	mark("rod_holds", math.abs((rodB.Position - rodA.Position).Magnitude - 3) < 0.6, tostring((rodB.Position - rodA.Position).Magnitude))
	mark("balls_socket", (bsB.Position - bsA.Position).Magnitude < 4, tostring((bsB.Position - bsA.Position).Magnitude))
	mark("align_position", (ap.Position - Vector3.new(origin.x - 25, origin.y + 10, origin.z - 14)).Magnitude < 1.5, tostring(ap.Position))
	mark("linear_velocity", lv.Position.X > origin.x - 19 or lv.AssemblyLinearVelocity.X > 2, tostring(lv.Position.X))
	mark("angular_velocity", av.CFrame.LookVector:Dot(avRot0.LookVector) < 0.9, tostring(av.CFrame.LookVector:Dot(avRot0.LookVector)))
	mark("vector_force", vf.Position.Y > origin.y + 2, tostring(vf.Position.Y))
	mark("torque", tq.CFrame.LookVector:Dot(Vector3.new(0, 0, -1)) < 0.9, tostring(tq.CFrame.LookVector))
	mark("line_force", (lfB.Position - lfA.Position).Magnitude < lfDist0 - 0.5, tostring((lfB.Position - lfA.Position).Magnitude))
	mark("body_velocity", bv.Position.Y > origin.y + 8, tostring(bv.Position.Y) .. " v=" .. tostring(bv.AssemblyLinearVelocity.Y))
	mark("body_position", math.abs(bp2.Position.Y - (origin.y + 12)) < 1.5, tostring(bp2.Position.Y))

	mark("body_force", bf.Position.Y > origin.y + 7, tostring(bf.Position.Y))
	mark("body_angular_velocity", bav.CFrame.LookVector:Dot(bavRot0.LookVector) < 0.9, tostring(bav.CFrame.LookVector:Dot(bavRot0.LookVector)))
	mark("nocollision", math.abs(ncb.Position.Y - nca.Position.Y) > 1.2, tostring(ncb.Position.Y - nca.Position.Y))
	mark("explosion_breaks", expW.Parent == nil or expW:IsDescendantOf(game) == false, tostring(expW.Parent))
	mark("assembly_mass", math.abs(com.AssemblyMass - 1.4) < 0.2, tostring(com.AssemblyMass))
	mark("massless_assembly", massless.Massless == true and math.abs(mlAnchor.AssemblyMass - 5.6) < 0.5, tostring(mlAnchor.AssemblyMass))
	mark("assembly_root", com.AssemblyRootPart == com or com.AssemblyRootPart == comB, com.AssemblyRootPart and com.AssemblyRootPart.Name or "nil")
	mark("root_part", com:GetRootPart() == com.AssemblyRootPart, tostring(com:GetRootPart()))
	mark("connected_parts", #com:GetConnectedParts(true) == 1, tostring(#com:GetConnectedParts(true)))
	mark("motor6d_moved", math.abs(m1.CFrame.Y - (m0.CFrame.Y - 2)) < 0.6, tostring(m1.CFrame.Y - m0.CFrame.Y))
end)

task.delay(7, function()
	mark("body_gyro", bg.CFrame.UpVector.Y > 0.8, tostring(bg.CFrame.UpVector))
	local passed, failed = 0, 0
	for name, ok in pairs(checks) do
		if ok then passed += 1 else failed += 1 end
	end
	print("E_DONE pass=" .. passed .. " fail=" .. failed)
end)

local charDone = false
Players.PlayerAdded:Connect(function(player)
	player.CharacterAdded:Connect(function(char)
		if charDone then return end
		charDone = true
		task.delay(2, function()
			local head = char:FindFirstChild("Head")
			local root = char:FindFirstChild("HumanoidRootPart")
			local torso = char:FindFirstChild("Torso") or char:FindFirstChild("UpperTorso")
			local neck = torso and torso:FindFirstChild("Neck")
			mark("char_neck", neck ~= nil and neck:IsA("Motor6D"), neck and neck.ClassName or "missing")
			local rootJoint = torso and (torso:FindFirstChild("RootJoint") or torso:FindFirstChild("Root"))
			mark("char_root", rootJoint ~= nil and rootJoint:IsA("Motor6D"), rootJoint and rootJoint.Name or "missing")
			local shoulder = torso and (torso:FindFirstChild("Right Shoulder") or torso:FindFirstChild("RightShoulder"))
			mark("char_shoulder", shoulder ~= nil and shoulder:IsA("Motor6D"), shoulder and shoulder.Name or "missing")
			if neck then
				neck:Destroy()
				task.wait(0.3)
				local hum = char:FindFirstChildOfClass("Humanoid")
				mark("neck_death", hum ~= nil and hum.Health <= 0, hum and tostring(hum.Health) or "no humanoid")
			end
		end)
	end)
end)
