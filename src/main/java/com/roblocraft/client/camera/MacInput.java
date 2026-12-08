package com.roblocraft.client.camera;

import com.roblocraft.Roblocraft;
import java.util.ArrayDeque;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFWNativeCocoa;
import org.lwjgl.system.APIUtil;
import org.lwjgl.system.Callback;
import org.lwjgl.system.CallbackI;
import org.lwjgl.system.JNI;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.system.Platform;
import org.lwjgl.system.libffi.FFICIF;
import org.lwjgl.system.libffi.LibFFI;
import org.lwjgl.system.macosx.DynamicLinkLoader;
import org.lwjgl.system.macosx.ObjCRuntime;

public final class MacInput {
    public record Scroll(boolean precise, boolean momentum, double x, double y, long at) {}

    private static final int RIGHT_DOWN = 3, RIGHT_UP = 4, SCROLL = 22, MAGNIFY = 30;
    private static final long MASK = 1L << RIGHT_DOWN | 1L << RIGHT_UP | 1L << SCROLL | 1L << MAGNIFY;
    private static final long CONTROL = 1L << 18;
    private static final long STALE = 2_000_000_000L;
    private static final long STRAY = 60_000_000L;
    private static final ArrayDeque<Scroll> SCROLLS = new ArrayDeque<>();
    private static boolean attempted, installed, replaying, controlAsRight;
    private static long window, windowObject, objcMsgSend;
    private static long selType, selMagnification, selScrollX, selScrollY, selPrecise, selMomentum, selWindow, selModifiers;
    private static double pinch;
    private static int nativeDowns, nativeUps, deliveredDowns, deliveredUps, logged;
    private static long strayDownSince, strayUpSince;
    private static Handler handler;

    public static boolean active() {
        return installed;
    }

    public static boolean supported() {
        return Platform.get() == Platform.MACOSX && !Boolean.getBoolean("roblocraft.nomacinput");
    }

    public static void install() {
        if (attempted || !supported()) return;
        var mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return;
        attempted = true;
        try {
            window = mc.getWindow().getWindow();
            windowObject = GLFWNativeCocoa.glfwGetCocoaWindow(window);
            objcMsgSend = ObjCRuntime.getLibrary().getFunctionAddress("objc_msgSend");
            long isa = DynamicLinkLoader.dlsym(DynamicLinkLoader.RTLD_DEFAULT, "_NSConcreteGlobalBlock");
            if (windowObject == 0 || objcMsgSend == 0 || isa == 0) {
                Roblocraft.LOGGER.warn("[MacInput] unavailable: window={} msgSend={} isa={}", windowObject, objcMsgSend, isa);
                return;
            }
            selType = ObjCRuntime.sel_getUid("type");
            selMagnification = ObjCRuntime.sel_getUid("magnification");
            selScrollX = ObjCRuntime.sel_getUid("scrollingDeltaX");
            selScrollY = ObjCRuntime.sel_getUid("scrollingDeltaY");
            selPrecise = ObjCRuntime.sel_getUid("hasPreciseScrollingDeltas");
            selMomentum = ObjCRuntime.sel_getUid("momentumPhase");
            selWindow = ObjCRuntime.sel_getUid("window");
            selModifiers = ObjCRuntime.sel_getUid("modifierFlags");
            handler = new Handler();
            long descriptor = MemoryUtil.nmemCalloc(1, 16);
            MemoryUtil.memPutLong(descriptor + 8, 32);
            long block = MemoryUtil.nmemCalloc(1, 32);
            MemoryUtil.memPutAddress(block, isa);
            MemoryUtil.memPutInt(block + 8, 1 << 28);
            MemoryUtil.memPutInt(block + 12, 0);
            MemoryUtil.memPutAddress(block + 16, handler.address());
            MemoryUtil.memPutAddress(block + 24, descriptor);
            long eventClass = ObjCRuntime.objc_getClass("NSEvent");
            long selMonitor = ObjCRuntime.sel_getUid("addLocalMonitorForEventsMatchingMask:handler:");
            long monitor = JNI.invokePPPPP(eventClass, selMonitor, MASK, block, objcMsgSend);
            installed = monitor != 0;
            Roblocraft.LOGGER.info("[MacInput] local event monitor {} (pinch, scroll phase, secondary click)", installed ? "installed" : "refused");
        } catch (Throwable t) {
            installed = false;
            Roblocraft.LOGGER.warn("[MacInput] could not install", t);
        }
    }

    private static final class Handler extends Callback implements CallbackI {
        private static final FFICIF CIF = APIUtil.apiCreateCIF(LibFFI.FFI_DEFAULT_ABI, LibFFI.ffi_type_pointer, LibFFI.ffi_type_pointer, LibFFI.ffi_type_pointer);

        Handler() {
            super(CIF);
        }

        @Override public FFICIF getCallInterface() {
            return CIF;
        }

        @Override public void callback(long ret, long args) {
            long event = MemoryUtil.memGetAddress(MemoryUtil.memGetAddress(args + org.lwjgl.system.Pointer.POINTER_SIZE));
            try {
                handle(event);
            } catch (Throwable t) {
                if (logged++ < 5) Roblocraft.LOGGER.warn("[MacInput] event handler failed", t);
            }
            MemoryUtil.memPutAddress(ret, event);
        }
    }

    private static boolean ours(long event) {
        long target = JNI.invokePPP(event, selWindow, objcMsgSend);
        return target == 0 || target == windowObject;
    }

    private static void handle(long event) {
        if (event == 0) return;
        int type = (int) JNI.invokePPP(event, selType, objcMsgSend);
        switch (type) {
            case MAGNIFY -> {
                if (!ours(event)) return;
                double amount = JNI.invokePPD(event, selMagnification, objcMsgSend);
                if (Double.isFinite(amount)) pinch += amount;
            }
            case SCROLL -> {
                if (!ours(event)) return;
                double x = JNI.invokePPD(event, selScrollX, objcMsgSend), y = JNI.invokePPD(event, selScrollY, objcMsgSend);
                if (x == 0 && y == 0) return;
                boolean precise = JNI.invokePPZ(event, selPrecise, objcMsgSend);
                boolean momentum = JNI.invokePPP(event, selMomentum, objcMsgSend) != 0;
                double scale = precise ? 0.1 : 1;
                if (SCROLLS.size() > 256) SCROLLS.clear();
                SCROLLS.add(new Scroll(precise, momentum, x * scale, y * scale, System.nanoTime()));
            }
            case RIGHT_DOWN -> {
                if (!ours(event)) return;
                nativeDowns++;
                log("rightMouseDown seen by NSEvent monitor (control=" + ((JNI.invokePPP(event, selModifiers, objcMsgSend) & CONTROL) != 0) + ")");
            }
            case RIGHT_UP -> {
                if (!ours(event)) return;
                nativeUps++;
                log("rightMouseUp seen by NSEvent monitor");
            }
            default -> {
            }
        }
    }

    private static void log(String message) {
        if (logged++ < 40) Roblocraft.LOGGER.info("[MacInput] {}", message);
    }

    public static double takePinch() {
        double value = pinch;
        pinch = 0;
        return value;
    }

    public static Scroll matchScroll(double x, double y) {
        long now = System.nanoTime();
        while (!SCROLLS.isEmpty()) {
            Scroll head = SCROLLS.poll();
            if (now - head.at() > STALE) continue;
            if (Math.abs(head.x() - x) < 1e-6 && Math.abs(head.y() - y) < 1e-6) return head;
        }
        return null;
    }

    public static int button(int button, int action, int mods) {
        if (Platform.get() != Platform.MACOSX || button != 0) return button;
        if (action == 1) {
            controlAsRight = (mods & org.lwjgl.glfw.GLFW.GLFW_MOD_CONTROL) != 0;
            return controlAsRight ? 1 : 0;
        }
        if (action == 0 && controlAsRight) {
            controlAsRight = false;
            return 1;
        }
        return button;
    }

    public static void pressed(int button, int action) {
        if (button != 1 || replaying) return;
        if (action == 1) deliveredDowns++;
        else if (action == 0) deliveredUps++;
    }

    private static void replay(Minecraft mc, int action) {
        replaying = true;
        try {
            ((com.roblocraft.mixin.client.MouseAccess) mc.mouseHandler).robloxPress(window, 1, action, 0);
        } finally {
            replaying = false;
        }
    }

    public static void tick() {
        if (!installed) return;
        if (!RobloxCamera.INSTANCE.active()) takePinch();
        try {
            long now = System.nanoTime();
            var mc = Minecraft.getInstance();
            if (nativeDowns > deliveredDowns) {
                if (strayDownSince == 0) strayDownSince = now;
                else if (now - strayDownSince > STRAY) {
                    strayDownSince = 0;
                    deliveredDowns = nativeDowns;
                    Roblocraft.LOGGER.info("[MacInput] secondary click press did not reach GLFW, replaying it as a right button press");
                    replay(mc, 1);
                }
            } else strayDownSince = 0;
            if (nativeUps > deliveredUps) {
                if (strayUpSince == 0) strayUpSince = now;
                else if (now - strayUpSince > STRAY) {
                    strayUpSince = 0;
                    deliveredUps = nativeUps;
                    Roblocraft.LOGGER.info("[MacInput] secondary click release did not reach GLFW, replaying it as a right button release");
                    replay(mc, 0);
                }
            } else strayUpSince = 0;
        } catch (Throwable t) {
            installed = false;
            Roblocraft.LOGGER.warn("[MacInput] disabled after failure", t);
        }
    }
}
