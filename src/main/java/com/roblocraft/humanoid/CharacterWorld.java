package com.roblocraft.humanoid;

import com.roblocraft.physics.HumanoidBody;
import com.roblocraft.physics.StaticBox;
import java.util.List;

/** What the character can touch, in studs: collidable boxes near it (Minecraft collision shapes and physics parts) and water cells. */
public interface CharacterWorld extends HumanoidBody.WaterField {
    List<StaticBox> statics();
    /** Moves anything in motion (physics parts) to where it is the given time into the tick; its pose was sampled at the tick's start. */
    default void advance(double seconds) {}
}
