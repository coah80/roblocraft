package com.roblocraft.client.gear;

import com.roblocraft.client.gear.impl.*;
import com.roblocraft.gear.GearKind;
import java.util.EnumMap;
import java.util.Map;

public final class GearClientBehaviors {
    private static final Map<GearKind, GearClientBehavior> ALL = new EnumMap<>(GearKind.class);
    static {
        for (GearClientBehavior b : new GearClientBehavior[]{
                new GravityCoilClientGear(),
                new SpeedCoilClientGear(),
                new FuseBombClientGear(),
                new DancePotionClientGear(),
                new SubspaceTripmineClientGear(),
                new DarkheartClientGear(),
                new IlluminaClientGear(),
                new VenomshankClientGear(),
                new HyperlaserGunClientGear(),
                new GrappleHookClientGear(),
                new BloxyColaClientGear(),
                new PizzaClientGear(),
                new WitchesBrewClientGear(),
                new FoodClientGear(GearKind.TURKEY_LEG),
                new FoodClientGear(GearKind.TACO),
                new FoodClientGear(GearKind.CAKE),
                new FoodClientGear(GearKind.CHEEZBURGER),
                new FoodClientGear(GearKind.CHOCOLATE_MILK),
                new FoodClientGear(GearKind.HOT_CHOCOLATE),
                new FoodClientGear(GearKind.ICE_CREAM),
        }) ALL.put(b.kind, b);
    }
    public static GearClientBehavior get(GearKind kind) { return ALL.get(kind); }
    public static Iterable<GearClientBehavior> all() { return ALL.values(); }
    private GearClientBehaviors() {}
}
