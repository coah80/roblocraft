package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxBrickColor;
import java.util.ArrayList;

final class TeamsService extends ServiceInstance {
    int nextId;

    TeamsService(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }

    @Override
    protected boolean acceptsChild(Instance child) {
        if (child instanceof Team && children.size() >= 128) throw env.error("Team limit reached: too many teams exist in this game");
        return true;
    }

    @Override
    protected void addedChild(Instance child) {
        if (!(child instanceof Team t)) return;
        t.teamId = ++nextId;
    }

    @Override
    protected void removedChild(Instance child) {
        if (child instanceof Team t) t.clearMembers();
    }

    void autoAssign(Player player) {
        if (!player.neutral || player.team != null) return;
        Team best = null;
        int count = Integer.MAX_VALUE;
        for (Instance c : children()) {
            if (!(c instanceof Team t) || !t.autoAssignable) continue;
            int n = t.members().size();
            if (n < count) {
                count = n;
                best = t;
            }
        }
        if (best != null) player.assignTeam(best);
    }

    Team findColor(RbxBrickColor color) {
        if (color == null) return null;
        for (Instance c : children()) if (c instanceof Team t && t.teamColor.number == color.number) return t;
        return null;
    }

    static void register(RbxEnv env) {
        ClassDesc c = env.register(new ClassDesc("Teams", env.cls("Instance"), false, true, e -> new TeamsService(e, e.cls("Teams"))));
        c.method("GetTeams", (e, s, a) -> {
            ArrayList<Instance> list = new ArrayList<>();
            for (Instance ch : s.children()) if (ch instanceof Team) list.add(ch);
            return Classes.pushList(e, a, list);
        });
        ClassDesc team = env.register(new ClassDesc("Team", env.cls("Instance"), true, false, e -> new Team(e, e.cls("Team"))));
        team.property("TeamColor", "BrickColor", (e, s) -> ((Team) s).teamColor.toLua(), (e, s, v) -> ((Team) s).setTeamColor((RbxBrickColor) v), PartClasses.BRICKCOLOR)
            .property("AutoAssignable", "bool", (e, s) -> ((Team) s).autoAssignable, (e, s, v) -> {
                boolean on = (Boolean) v;
                if (((Team) s).autoAssignable == on) return;
                ((Team) s).autoAssignable = on;
                s.changed("AutoAssignable");
                if (on && s.parent instanceof TeamsService svc && e.players() != null) for (Player p : e.players().players()) svc.autoAssign(p);
            }, Conv.BOOL)
            .method("GetPlayers", (e, s, a) -> {
                if (!(s.parent instanceof TeamsService)) throw a.fail("Team:GetPlayers() failed because team must be a child of the Teams service");
                return Classes.pushList(e, a, new ArrayList<>(((Team) s).members()));
            })
            .event("PlayerAdded", s -> s.event("PlayerAdded"))
            .event("PlayerRemoved", s -> s.event("PlayerRemoved"));
    }
}
