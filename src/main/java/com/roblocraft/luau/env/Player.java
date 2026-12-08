package com.roblocraft.luau.env;

import com.roblocraft.luau.env.types.RbxBrickColor;
import java.util.function.Consumer;

public final class Player extends Instance {
    public Players.PlayerHost host;
    public Model character;
    com.roblocraft.luau.env.types.RbxCFrame cameraCFrame = com.roblocraft.luau.env.types.RbxCFrame.IDENTITY;
    double cameraFov = 70;
    com.roblocraft.luau.env.types.RbxVector2 cameraViewport = com.roblocraft.luau.env.types.RbxVector2.ZERO;
    public com.roblocraft.client.avatar.R15Rig.Layout characterLayout;
    com.roblocraft.luau.env.types.RbxCFrame[] characterRest, characterHold;
    public boolean appearanceLoaded;
    String appearanceKey,appearanceMetadata;
    com.roblocraft.roblox.R15Data appearanceRig;
    java.util.Map<Integer,String> appearanceTemplates;
    public boolean neutral = true;
    public Team team;
    public RbxBrickColor teamColor = RbxBrickColor.byNumber(1);
    final PlayerIdentity identity=new PlayerIdentity(this);
    public Mouse mouse;
    public long userId;
    public String displayName = "";
    public double zoomMin = 0.5;
    public double zoomMax = 400;
    public boolean guiSeeded;
    boolean scriptsSeeded;
    final java.util.Set<Instance> persistentGuis = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
    boolean toolLimitWarned;

    Player(RbxEnv env, ClassDesc cls) {
        super(env, cls);
    }
    @Override protected int memorySize(){return 1024+(characterRest==null?0:15*64)+(identity==null?0:identity.memorySize())+(persistentGuis==null?0:persistentGuis.size()*64);}

    public Model character() {
        return character;
    }

    public void assignTeam(Team next) {
        boolean nextNeutral = next == null;
        RbxBrickColor nextColor = next == null ? RbxBrickColor.byNumber(1) : next.teamColor;
        if (team == next && neutral == nextNeutral && sameColor(teamColor, nextColor)) return;
        Team old = team;
        boolean colorChanged = !sameColor(teamColor, nextColor);
        boolean neutralChanged = neutral != nextNeutral;
        team = next;
        neutral = nextNeutral;
        teamColor = nextColor;
        if (old != team) changed("Team");
        if (colorChanged) changed("TeamColor");
        if (neutralChanged) changed("Neutral");
        if (old != null && old != next) {
            RbxSignal s = old.eventIfExists("PlayerRemoved");
            if (s != null) s.fire(this);
        }
        if (next != null && next != old) {
            RbxSignal s = next.eventIfExists("PlayerAdded");
            if (s != null) s.fire(this);
        }
    }

    public void assignNeutral(boolean value) {
        if (value) assignTeam(null);
        else if (neutral) {
            neutral = false;
            changed("Neutral");
        }
    }

    public void assignTeamColor(RbxBrickColor color) {
        RbxBrickColor next = color == null ? RbxBrickColor.byNumber(1) : color;
        Team match = null;
        Instance teams = env.game.findService("Teams");
        if (teams instanceof TeamsService svc) match = svc.findColor(next);
        if (match != null) {
            assignTeam(match);
            return;
        }
        if (team == null && !neutral && sameColor(teamColor, next)) return;
        Team old = team;
        boolean colorChanged = !sameColor(teamColor, next);
        boolean neutralChanged = neutral;
        team = null;
        neutral = false;
        teamColor = next;
        if (old != null) changed("Team");
        if (colorChanged) changed("TeamColor");
        if (neutralChanged) changed("Neutral");
        if (old != null) {
            RbxSignal s = old.eventIfExists("PlayerRemoved");
            if (s != null) s.fire(this);
        }
    }

    static boolean sameColor(RbxBrickColor a, RbxBrickColor b) {
        return a == b || (a != null && b != null && a.number == b.number);
    }

    public Humanoid humanoid() {
        if (character == null) return null;
        for (Instance c : character.children) if (c instanceof Humanoid h) return h;
        return null;
    }

    @Override
    protected boolean acceptsChild(Instance child) {
        return true;
    }

    @Override
    protected void copyPropertiesTo(Instance copy) {
        Player p = (Player) copy;
        p.userId = host == null ? userId : host.userId();
        p.displayName = host == null ? displayName : host.displayName();
        p.zoomMin = zoomMin;
        p.zoomMax = zoomMax;
        p.neutral = neutral;
        p.guiSeeded = guiSeeded;
    }

    @Override
    protected void traceExtra(Consumer<Object> marker) {
        if (character != null) marker.accept(character.userdata(env));
        if (team != null) marker.accept(team.userdata(env));
        if (mouse != null) marker.accept(mouse.userdata(env));
    }
}
