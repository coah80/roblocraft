package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxBrickColor;
import java.util.ArrayList;

public final class Team extends Instance {
    public RbxBrickColor teamColor = RbxBrickColor.byNumber(1);
    public boolean autoAssignable = true;
    public int teamId;

    Team(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }

    public ArrayList<Player> members() {
        ArrayList<Player> out = new ArrayList<>();
        if (env.players() == null) return out;
        for (Player p : env.players().players()) if (p.team == this && !p.neutral) out.add(p);
        return out;
    }

    void clearMembers() {
        for (Player p : members()) p.assignTeam(null);
    }

    void setTeamColor(RbxBrickColor color) {
        if (color == null) color = RbxBrickColor.byNumber(1);
        if (teamColor != null && teamColor.number == color.number) return;
        teamColor = color;
        changed("TeamColor");
        for (Player p : members()) {
            p.teamColor = color;
            p.changed("TeamColor");
        }
    }

    @Override
    protected void copyPropertiesTo(Instance copy) {
        Team t = (Team) copy;
        t.teamColor = teamColor;
        t.autoAssignable = autoAssignable;
    }

    @Override
    protected int memorySize() {
        return 512;
    }

    @Override
    protected void onDestroyed() {
        clearMembers();
    }
}
