package com.roblocraft.gear;

import com.roblocraft.gear.impl.*;
import java.util.EnumMap;
import java.util.Map;

public final class GearBehaviors {
    private static final Map<GearKind, GearBehavior> ALL = new EnumMap<>(GearKind.class);
    static {
        for (GearBehavior b : new GearBehavior[]{
                new GravityCoilGear(),
                new SpeedCoilGear(),
                new FuseBombGear(),
                new DancePotionGear(),
                new SubspaceTripmineGear(),
                new DarkheartGear(),
                new IlluminaGear(),
                new VenomshankGear(),
                new HyperlaserGunGear(),
                new GrappleHookGear(),
                new BloxyColaGear(),
                new PizzaGear(),
                new WitchesBrewGear(),
                new EatFoodGear(GearKind.TURKEY_LEG,1.6f,16,"turkey_leg_13076573","turkey_leg_13075805"),
                new EatFoodGear(GearKind.TACO,1.6f,16,"taco_15174422","taco_15047813"),
                new EatFoodGear(GearKind.CAKE,1.6f,16,"cake_16213987","cake_16213987"),
                new EatFoodGear(GearKind.CHEEZBURGER,1.6f,16,"cheezburger_16647570","cheezburger_16647579"),
                new EatFoodGear(GearKind.CHOCOLATE_MILK,5,26,"chocolate_milk_21391806","chocolate_milk_21391849"),
                new HotChocolateGear(),
                new IceCreamGear(),
        }) ALL.put(b.kind, b);
    }
    public static GearBehavior get(GearKind kind) { return ALL.get(kind); }
    public static Iterable<GearBehavior> all() { return ALL.values(); }
    private GearBehaviors() {}
}
