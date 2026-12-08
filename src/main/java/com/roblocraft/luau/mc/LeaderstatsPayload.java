package com.roblocraft.luau.mc;

import com.roblocraft.Roblocraft;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record LeaderstatsPayload(List<String> columns, List<Row> rows) implements CustomPacketPayload {
    public record Row(UUID player, List<String> values, List<Double> numbers) {}

    public static final Type<LeaderstatsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, "luau_leaderstats"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LeaderstatsPayload> CODEC = StreamCodec.of((b, p) -> {
        b.writeVarInt(p.columns.size());
        for (String c : p.columns) b.writeUtf(c, 256);
        b.writeVarInt(p.rows.size());
        for (Row r : p.rows) {
            b.writeUUID(r.player);
            b.writeVarInt(r.values.size());
            for (int i = 0; i < r.values.size(); i++) {
                b.writeUtf(r.values.get(i), 256);
                Double n = r.numbers.get(i);
                b.writeBoolean(n != null);
                if (n != null) b.writeDouble(n);
            }
        }
    }, b -> {
        int nc = b.readVarInt();
        List<String> cols = new ArrayList<>();
        for (int i = 0; i < nc; i++) cols.add(b.readUtf(256));
        int nr = b.readVarInt();
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < nr; i++) {
            UUID id = b.readUUID();
            int nv = b.readVarInt();
            List<String> values = new ArrayList<>();
            List<Double> numbers = new ArrayList<>();
            for (int j = 0; j < nv; j++) {
                values.add(b.readUtf(256));
                numbers.add(b.readBoolean() ? b.readDouble() : null);
            }
            rows.add(new Row(id, values, numbers));
        }
        return new LeaderstatsPayload(cols, rows);
    });

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
