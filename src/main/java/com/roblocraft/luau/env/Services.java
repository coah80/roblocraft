package com.roblocraft.luau.env;

import com.roblocraft.luau.vm.LuaState;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Set;

final class Services {
    private Services() {}

    static String defaultName(String className) {
        return switch (className) {
            case "RunService" -> "Run Service";
            case "TeleportService" -> "Teleport Service";
            case "ScriptContext" -> "Script Context";
            case "TaskScheduler" -> "Task Scheduler";
            case "RolloutValidationService" -> "Rollout Validation Service";
            case "VirtualUser", "AnimationFromVideoCreatorService", "AssetDeliveryProxy", "InstanceRegistryService", "IntegrityService",
                "StartupMessageService", "TraceRouteService", "VideoScreenCaptureService", "VisibilityCheckDispatcher" -> "Instance";
            default -> className;
        };
    }

    private static Set<String> words(String s) {
        return new LinkedHashSet<>(Arrays.asList(s.split(" ")));
    }

    static final Set<String> SERVER_START = words("AdService AnalyticsService AnimationClipProvider AssetService AvatarCreationService AvatarEditorService BadgeService " +
        "BrowserService CaptureService ChangeHistoryService Chat ClusterPacketCache CollectionService CommerceService ConfigureServerService " +
        "ContentProvider ContextActionService CookiesService DataStoreService Debris EncodingService FeatureRestrictionManager " +
        "FriendService GamePassService GamepadService GenerationService GroupService GuiService GuidRegistryService HapticService " +
        "HeapProfilerService HttpRbxApiService HttpService InsertService VirtualUser InstanceExtensionsService JointsService " +
        "KeyboardService KeyframeSequenceProvider Lighting LocalizationService LogService LuaWebService MLService MarketplaceService " +
        "MaterialService MemStorageService MemoryStoreService MessagingService MicroProfilerService ModerationService MouseService " +
        "NetworkServer NotificationService OpenCloudService PackageService Packages PathfindingService PermissionsService " +
        "PhysicsService PlacesService Players PluginManagementService PointsService PolicyService ProcessInstancePhysicsService " +
        "ProximityPromptService PublishService RecommendationService ReflectionService RemoteCommandService RemoteDebuggerServer " +
        "ReplicatedFirst ReplicatedStorage RunService ScriptContext ScriptProfilerService ScriptService Selection SelectionHighlightManager " +
        "ServerScriptService ServerStorage ServiceVisibilityService SharedTableRegistry SlimContentProvider SocialService " +
        "SoundService SpawnerService StarterGui StarterPack StarterPlayer Stats StudioTestService StylingService Teams TeleportService " +
        "TestService TextChatService TextService TimerService TouchInputService TweenService UGCValidationService UniqueIdLookupService " +
        "UserInputService UserService VRService VideoCaptureService VideoService VirtualInputManager VoiceChatService Workspace");
    static final Set<String> SERVER_LAZY = words("AnimationFromVideoCreatorService AssetDeliveryProxy InstanceRegistryService IntegrityService StartupMessageService " +
        "TraceRouteService VideoScreenCaptureService VisibilityCheckDispatcher ConfigService CoreGuiConfiguration CreatorStoreService " +
        "ExperienceNotificationService FeatureMatchingService GenericChallengeService Geometry GeometryService HeightmapImporterService " +
        "MatchmakingService MomentsService PlayerDataService PlayerViewService PopLatencyService Preloaded QueueService SceneAnalysisService " +
        "SessionCheckService TextBoxService UIDragDetectorService VRStatusService Visit VisualizationModeService VoiceChatInternal");
    static final Set<String> CLIENT_START = words("AdService AnalyticsService AnimationClipProvider AssetService AvatarCreationService AvatarEditorService BadgeService " +
        "BrowserService CaptureService ChangeHistoryService Chat CollectionService CommerceService ContentProvider ContextActionService " +
        "ControllerService CookiesService CreatorStoreService Debris EncodingService ExperienceNotificationService FeatureRestrictionManager " +
        "FriendService GamePassService GamepadService GenerationService GenericChallengeService GroupService GuiService GuidRegistryService " +
        "HSRDataContentProvider HapticService HeapProfilerService HttpRbxApiService HttpService InsertService PackageService " +
        "InstanceExtensionsService JointsService KeyboardService KeyframeSequenceProvider Lighting LocalizationService LogService " +
        "LuaWebService MarketplaceService MaterialService MemStorageService MeshContentProvider MicroProfilerService ModerationService " +
        "MouseService NetworkClient NotificationService Packages PathfindingService PermissionsService PhysicsService PlacesService " +
        "Players PluginManagementService PointsService PolicyService ProcessInstancePhysicsService ProximityPromptService " +
        "PublishService RecommendationService ReflectionService RemoteCommandService RemoteDebuggerServer ReplicatedFirst " +
        "ReplicatedStorage RunService ScriptContext ScriptProfilerService ScriptService Selection SelectionHighlightManager " +
        "ServerScriptService ServerStorage ServiceVisibilityService SharedTableRegistry SlimContentProvider SocialService " +
        "SolidModelContentProvider SoundService StarterGui StarterPack StarterPlayer Stats StudioTestService StylingService " +
        "Teams TeleportService TestService TextBoxService TextChatService TextService TimerService TouchInputService TweenService " +
        "UGCValidationService UIDragDetectorService UniqueIdLookupService UserInputService UserService VRService VideoCaptureService " +
        "VideoService VirtualInputManager Visit VoiceChatService Workspace");
    static final Set<String> CLIENT_LAZY = words("AnimationFromVideoCreatorService AssetDeliveryProxy ConfigService CoreGuiConfiguration FeatureMatchingService Geometry " +
        "GeometryService HeightmapImporterService InstanceRegistryService IntegrityService MatchmakingService MomentsService " +
        "PlayerDataService PlayerViewService PopLatencyService Preloaded QueueService SceneAnalysisService SessionCheckService " +
        "StartupMessageService TraceRouteService VRStatusService VideoScreenCaptureService VirtualUser VisibilityCheckDispatcher " +
        "VisualizationModeService VoiceChatInternal DataStoreService MessagingService MemoryStoreService MLService");

    static boolean known(RbxEnv env, String name) {
        return name.length() <= 1 || env.cls(name) != null;
    }

    static boolean reachable(RbxEnv env, String name) {
        boolean client = env.client || env.host.clientSide();
        return (client ? CLIENT_START : SERVER_START).contains(name) || (client ? CLIENT_LAZY : SERVER_LAZY).contains(name);
    }

    static String createError(RbxEnv env, Instance game, String name) {
        boolean client = env.client || env.host.clientSide();
        return switch (name) {
            case "LuaSettings", "NetworkSettings", "TaskScheduler", "UserGameSettings" -> "Invalid parent for Service. " + name + " cannot be parented to " + game.name() + " .";
            case "NetworkClient" -> client ? null : "The current thread cannot create 'NetworkClient' (lacking capability Plugin)";
            case "NetworkServer" -> client ? "The current thread cannot create 'NetworkServer' (lacking capability RobloxEngine)" : null;
            default -> null;
        };
    }

    static final String[] SERVICE_ORDER = {
        "Workspace", "Players", "Lighting", "ReplicatedFirst", "ReplicatedStorage", "ServerScriptService", "ServerStorage", "StarterGui",
        "StarterPack", "StarterPlayer", "Teams", "SoundService", "Chat", "RunService", "Debris", "HttpService", "TweenService",
        "CollectionService", "TextService", "UserInputService", "ContextActionService", "MarketplaceService", "PhysicsService",
        "ProximityPromptService", "TestService", "LogService", "DataStoreService", "InsertService", "PointsService", "GuiService", "ContentProvider"
    };
}

final class DataModel extends Instance {
    Workspace workspace;
    RunService runService;
    Players players;
    final LinkedHashMap<String, Instance> services = new LinkedHashMap<>();

    DataModel(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }

    void setupServices() {
        Set<String> start = env.client || env.host.clientSide() ? Services.CLIENT_START : Services.SERVER_START;
        for (String name : Services.SERVICE_ORDER) if (start.contains(name)) service(name);
        for (String name : start) service(name);
        parentLocked = false;
        finish();
    }

    Instance service(String name) {
        Instance s = services.get(name);
        if (s != null) return s;
        ClassDesc c = env.cls(name);
        if (c == null || !c.service) return null;
        s = c.factory.apply(env);
        s.name = name.equals("PackageService") && (env.client || env.host.clientSide()) ? "Instance" : Services.defaultName(name);
        services.put(name, s);
        if (!s.name.equals(name) && !s.name.equals("Instance") && cls.member(name) == null) cls.readonly(name, "Instance", (e, model) -> Classes.ud(e, ((DataModel) model).service(name)));
        s.setParent(this);
        s.parentLocked = true;
        if (name.equals("Stats")) PlatformServices.statsTree(env, s);
        if (name.equals("JointsService") || name.equals("SpawnerService")) s.archivable = false;
        if (s instanceof Workspace w) {
            workspace = w;
            w.terrain = (Terrain) env.create("Terrain");
            w.terrain.setParent(w);
            w.terrain.parentLocked = true;
        }
        if (s instanceof RunService r) runService = r;
        if (s instanceof Players p) players = p;
        return s;
    }

    void finish() {
        Starters.ensure(env);
        if (workspace.current == null) {
            Camera camera = (Camera) env.create("Camera");
            camera.name = "Camera";
            camera.cameraType = env.client || env.host.clientSide() ? "Custom" : "Fixed";
            camera.setParent(workspace);
            workspace.current = camera;
        }
    }

    Instance findService(String name) {
        return services.get(name);
    }
}

class ServiceInstance extends Instance {
    ServiceInstance(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }
}

final class RunService extends ServiceInstance {
    RunService(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }

    private static final class Simulation {
        final RbxSignal signal;
        final double step;
        final int priority;
        double owed;

        Simulation(RbxSignal signal, double step, int priority) {
            this.signal = signal;
            this.step = step;
            this.priority = priority;
        }
    }

    private final java.util.ArrayList<Simulation> simulations = new java.util.ArrayList<>();
    private int simulationIds;

    RbxSignal simulation(Object frequency, int priority) {
        com.roblocraft.luau.env.types.RbxEnumItem item = frequency == null ? null : com.roblocraft.luau.env.types.RbxEnumItem.from(frequency);
        double step = switch (item == null ? "Hz30" : item.name) {
            case "Hz60" -> 1.0 / 60;
            case "Hz15" -> 1.0 / 15;
            case "Hz10" -> .1;
            case "Hz5" -> .2;
            case "Hz1" -> 1;
            default -> 1.0 / 30;
        };
        RbxSignal signal = event("Simulation#" + ++simulationIds);
        simulations.add(new Simulation(signal, step, priority));
        simulations.sort(java.util.Comparator.comparingInt(s -> s.priority));
        return signal;
    }

    private void simulate(double dt) {
        if (simulations.isEmpty()) return;
        for (Simulation s : new java.util.ArrayList<>(simulations)) {
            if (!s.signal.hasListeners()) {
                simulations.remove(s);
                continue;
            }
            s.owed += dt;
            while (s.owed >= s.step - 1e-9) {
                s.owed -= s.step;
                s.signal.fire(s.step);
                env.scheduler.settle();
                if (s.owed >= s.step - 1e-9) CharacterPush.fall(env, s.step);
            }
        }
    }

    void fireFrame(double dt) {
        RbxSignal animation = eventIfExists("PreAnimation");
        if (animation != null) animation.fire(dt);
        RbxSignal stepped = eventIfExists("Stepped");
        if (stepped != null) stepped.fire(env.scheduler.gameTime(), dt);
        RbxSignal pre = eventIfExists("PreSimulation");
        if (pre != null) pre.fire(dt);
        simulate(dt);
        RbxSignal post = eventIfExists("PostSimulation");
        if (post != null) post.fire(dt);
        RbxSignal heartbeat = eventIfExists("Heartbeat");
        if (heartbeat != null) heartbeat.fire(dt);
    }
}

final class Lighting extends ServiceInstance {
    double hours = 14;

    Lighting(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }

    static String format(double hours) {
        double wrapped = ((hours % 24) + 24) % 24;
        int h = (int) wrapped;
        int m = (int) ((wrapped - h) * 60);
        int sec = (int) Math.round((wrapped - h - m / 60.0) * 3600);
        if (sec >= 60) { sec -= 60; m++; }
        if (m >= 60) { m -= 60; h = (h + 1) % 24; }
        return String.format("%02d:%02d:%02d", h, m, sec);
    }

    static Double parse(String tod) {
        if (tod == null) return null;
        String[] parts = tod.split(":");
        if (parts.length > 3) return null;
        try {
            double h = Integer.parseInt(parts[0].trim());
            double m = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : 0;
            double sec = parts.length > 2 ? (int) Double.parseDouble(parts[2].trim()) : 0;
            return h + m / 60.0 + sec / 3600.0;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    void setHours(double value) {
        if (!Double.isFinite(value)) return;
        this.hours = ((value % 24) + 24) % 24;
        env.host.lightingTime(this.hours);
        changed("ClockTime");
        changed("TimeOfDay");
    }
}

final class Debris extends ServiceInstance {
    Debris(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }

    void addItem(Instance item, double lifetime) {
        double life = lifetime == lifetime ? lifetime : 10;
        double due = env.scheduler.gameTime() + Math.max(life, 0);
        env.addTimer(due, () -> {
            if (!item.destroyed()) item.destroy();
        });
    }
}

class Folder extends Instance {
    Folder(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }
}

