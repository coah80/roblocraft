local root = Instance.new("Part")
root.Name = "Root"
root.Size = Vector3.new(2, 2, 1)
root.CFrame = CFrame.new(0, 8, 0)
root.Anchored = false
root.Parent = workspace

local sensor = Instance.new("ControllerPartSensor")
sensor.SensorMode = Enum.SensorMode.Floor
sensor.SearchDistance = 12
sensor.Parent = root

local ground = Instance.new("GroundController")
ground.GroundOffset = 2
ground.Parent = root

local air = Instance.new("AirController")
air.Parent = root

local manager = Instance.new("ControllerManager")
manager.RootPart = root
manager.GroundSensor = sensor
manager.ActiveController = ground
manager.BaseMoveSpeed = 16
manager.BaseTurnSpeed = 8
manager.MovingDirection = Vector3.new(1, 0, 0)
manager.FacingDirection = Vector3.new(1, 0, 0)
manager.UpDirection = Vector3.new(0, 1, 0)
manager.Parent = root

sensor:Sense()

local board = Instance.new("SkateboardPlatform")
board.Size = Vector3.new(2, 0.4, 4)
board.CFrame = CFrame.new(6, 8, 0)
board.Anchored = true
board.Steer = 0
board.Throttle = 0
board.Parent = workspace

print("controller", manager.ActiveController.ClassName, sensor.SensorMode, root.Position)
print("skate", board.ClassName, board.Steer, board.Throttle)
