package com.roblocraft.physics;

public enum Material {
    Plastic(.7, .3, .5, 1),
    SmoothPlastic(.7, .2, .5, 1),
    Neon(.7, .3, .2, 1),
    Wood(.35, .48, .2, 1),
    WoodPlanks(.35, .48, .2, 1),
    Marble(2.563, .2, .17, 1),
    Slate(2.691, .4, .2, 1),
    Concrete(2.403, .7, .2, .3),
    Granite(2.691, .4, .2, 1),
    Brick(1.922, .8, .15, .3),
    Pebble(2.403, .4, .17, 1),
    Cobblestone(2.691, .5, .17, 1),
    CorrodedMetal(7.85, .7, .2, 1),
    DiamondPlate(7.85, .35, .25, 1),
    Foil(7.7, .4, .25, 1),
    Metal(7.85, .4, .25, 1),
    Grass(.9, .4, .1, 1),
    Sand(1.602, .5, .05, 5),
    Fabric(.7, .35, .05, 1),
    Ice(.919, .02, .15, 3),
    Water(1, .005, .01, 1),
    Rock(2.691, .5, .17, 1),
    Sandstone(2.691, .5, .15, 5),
    Basalt(2.691, .7, .15, .3),
    Ground(.9, .45, .1, 1),
    Mud(.9, .3, .07, 1),
    Snow(.9, .3, .03, 1),
    Glass(.7, .2, .5, 1);
    public final double density, friction, elasticity, frictionWeight, elasticityWeight;

    Material(double density, double friction, double elasticity, double weight) {
        this.density = density;
        this.friction = friction;
        this.elasticity = elasticity;
        frictionWeight = weight;
        elasticityWeight = 1;
    }

    public double frictionWith(Material b) {
        return (friction * frictionWeight + b.friction * b.frictionWeight)
                / (frictionWeight + b.frictionWeight);
    }

    public double elasticityWith(Material b) {
        return elasticityWith(b, elasticity);
    }

    public double elasticityWith(Material b, double ownElasticity) {
        return (ownElasticity * elasticityWeight + b.elasticity * b.elasticityWeight)
                / (elasticityWeight + b.elasticityWeight);
    }
}
