package com.roblocraft.luau.mc;

import com.roblocraft.Roblocraft;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record TeamsPayload(List<Team> teams, List<Member> members) implements CustomPacketPayload {
    public record Team(int id, String name, String colorName, int rgb) {}

    public record Member(UUID player, boolean neutral, String colorName, int rgb) {}

    public static final Type<TeamsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "luau_teams"));
    public static final StreamCodec<RegistryFriendlyByteBuf, TeamsPayload> CODEC = StreamCodec.of((b, p) -> {
        b.writeVarInt(p.teams.size());
        for (Team t : p.teams) {
            b.writeVarInt(t.id);
            b.writeUtf(t.name.length() <= 256 ? t.name : t.name.substring(0, 256), 256);
            b.writeUtf(t.colorName, 256);
            b.writeInt(t.rgb);
        }
        b.writeVarInt(p.members.size());
        for (Member m : p.members) {
            b.writeUUID(m.player);
            b.writeBoolean(m.neutral);
            b.writeUtf(m.colorName, 256);
            b.writeInt(m.rgb);
        }
    }, b -> {
        int nt = b.readVarInt();
        if (nt < 0 || nt > 128) throw new IllegalArgumentException("Invalid team count");
        List<Team> teams = new ArrayList<>();
        for (int i = 0; i < nt; i++) {
            Team t = new Team(b.readVarInt(), b.readUtf(256), b.readUtf(256), b.readInt());
            if (i < 128) teams.add(t);
        }
        int nm = b.readVarInt();
        if (nm < 0 || nm > 1024) throw new IllegalArgumentException("Invalid team member count");
        List<Member> members = new ArrayList<>();
        for (int i = 0; i < nm; i++) {
            Member m = new Member(b.readUUID(), b.readBoolean(), b.readUtf(256), b.readInt());
            if (i < 1024) members.add(m);
        }
        return new TeamsPayload(teams, members);
    });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
