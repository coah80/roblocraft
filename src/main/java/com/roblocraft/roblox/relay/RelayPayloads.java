package com.roblocraft.roblox.relay;

import com.roblocraft.Roblocraft;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Packets of the avatar relay. A client uploads a bundle (begin, ack, chunks); the server tells every client which bundle is current for each Roblox user (offer) and
 * sends the chunks of one on request. Every array is length-limited by its codec, so a packet can never make a receiver allocate more than {@link RelayLimits#CHUNK} bytes.
 */
public final class RelayPayloads {
    private RelayPayloads() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> typeOf(String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Roblocraft.MOD_ID, name));
    }
    private static byte[] readHash(RegistryFriendlyByteBuf buf) {
        byte[] hash = buf.readByteArray(32);
        if (hash.length != 32) throw new DecoderException("Bad hash length");
        return hash;
    }
    private static void writeHash(RegistryFriendlyByteBuf buf, byte[] hash) {
        if (hash.length != 32) throw new IllegalArgumentException("Bad hash length");
        buf.writeByteArray(hash);
    }

    /** Server to clients: this bundle is the current one for (userId, rig). {@code score} is the richness the server computed from the bundle itself. */
    public record Offer(long userId, int rig, byte[] hash, int size, int score) implements CustomPacketPayload {
        public static final Type<Offer> TYPE = typeOf("relay_offer");
        public static final StreamCodec<RegistryFriendlyByteBuf, Offer> CODEC = StreamCodec.of(
            (buf, p) -> { buf.writeLong(p.userId); buf.writeByte(p.rig); writeHash(buf, p.hash); buf.writeVarInt(p.size); buf.writeVarInt(p.score); },
            buf -> new Offer(buf.readLong(), buf.readByte(), readHash(buf), buf.readVarInt(), buf.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client to server: I have a bundle of {@code size} bytes ({@code chunks} chunks, sha-256 {@code hash}) for (userId, rig); {@code score} is the sender's own estimate. */
    public record UploadBegin(long userId, int rig, byte[] hash, int size, int chunks, int score) implements CustomPacketPayload {
        public static final Type<UploadBegin> TYPE = typeOf("relay_upload_begin");
        public static final StreamCodec<RegistryFriendlyByteBuf, UploadBegin> CODEC = StreamCodec.of(
            (buf, p) -> { buf.writeLong(p.userId); buf.writeByte(p.rig); writeHash(buf, p.hash); buf.writeVarInt(p.size); buf.writeVarInt(p.chunks); buf.writeVarInt(p.score); },
            buf -> new UploadBegin(buf.readLong(), buf.readByte(), readHash(buf), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server to uploader: the upload of this hash may go ahead ({@code reason} 0) or is refused for the given {@link Reason}. */
    public record UploadAck(byte[] hash, int reason) implements CustomPacketPayload {
        public static final Type<UploadAck> TYPE = typeOf("relay_upload_ack");
        public static final StreamCodec<RegistryFriendlyByteBuf, UploadAck> CODEC = StreamCodec.of(
            (buf, p) -> { writeHash(buf, p.hash); buf.writeByte(p.reason); },
            buf -> new UploadAck(readHash(buf), buf.readByte()));
        public boolean accepted() { return reason == Reason.OK; }
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client to server: chunk {@code index} of the upload that was acknowledged. */
    public record UploadChunk(int index, byte[] data) implements CustomPacketPayload {
        public static final Type<UploadChunk> TYPE = typeOf("relay_upload_chunk");
        public static final StreamCodec<RegistryFriendlyByteBuf, UploadChunk> CODEC = StreamCodec.of(
            (buf, p) -> { buf.writeVarInt(p.index); buf.writeByteArray(p.data); },
            buf -> new UploadChunk(buf.readVarInt(), buf.readByteArray(RelayLimits.CHUNK)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Client to server: send me the bundle with this hash (it must be a current offer). */
    public record Request(byte[] hash) implements CustomPacketPayload {
        public static final Type<Request> TYPE = typeOf("relay_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of(
            (buf, p) -> writeHash(buf, p.hash),
            buf -> new Request(readHash(buf)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server to client: chunk {@code index} of {@code count} of the requested bundle. */
    public record Chunk(byte[] hash, int index, int count, byte[] data) implements CustomPacketPayload {
        public static final Type<Chunk> TYPE = typeOf("relay_chunk");
        public static final StreamCodec<RegistryFriendlyByteBuf, Chunk> CODEC = StreamCodec.of(
            (buf, p) -> { writeHash(buf, p.hash); buf.writeVarInt(p.index); buf.writeVarInt(p.count); buf.writeByteArray(p.data); },
            buf -> new Chunk(readHash(buf), buf.readVarInt(), buf.readVarInt(), buf.readByteArray(RelayLimits.CHUNK)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ClipOffer(long assetId, byte[] hash, int size) implements CustomPacketPayload {
        public static final Type<ClipOffer> TYPE = typeOf("relay_clip_offer");
        public static final StreamCodec<RegistryFriendlyByteBuf, ClipOffer> CODEC = StreamCodec.of(
            (buf, p) -> { buf.writeLong(p.assetId); writeHash(buf, p.hash); buf.writeVarInt(p.size); },
            buf -> new ClipOffer(buf.readLong(), readHash(buf), buf.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ClipWanted(long assetId) implements CustomPacketPayload {
        public static final Type<ClipWanted> TYPE = typeOf("relay_clip_wanted");
        public static final StreamCodec<RegistryFriendlyByteBuf, ClipWanted> CODEC = StreamCodec.of(
            (buf, p) -> buf.writeLong(p.assetId),
            buf -> new ClipWanted(buf.readLong()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ClipWant(long assetId) implements CustomPacketPayload {
        public static final Type<ClipWant> TYPE = typeOf("relay_clip_want");
        public static final StreamCodec<RegistryFriendlyByteBuf, ClipWant> CODEC = StreamCodec.of(
            (buf, p) -> buf.writeLong(p.assetId),
            buf -> new ClipWant(buf.readLong()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record ClipUploadBegin(long assetId, long ownerId, byte[] hash, int size, int chunks) implements CustomPacketPayload {
        public static final Type<ClipUploadBegin> TYPE = typeOf("relay_clip_upload_begin");
        public static final StreamCodec<RegistryFriendlyByteBuf, ClipUploadBegin> CODEC = StreamCodec.of(
            (buf, p) -> { buf.writeLong(p.assetId); buf.writeLong(p.ownerId); writeHash(buf, p.hash); buf.writeVarInt(p.size); buf.writeVarInt(p.chunks); },
            buf -> new ClipUploadBegin(buf.readLong(), buf.readLong(), readHash(buf), buf.readVarInt(), buf.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Why the server refused or aborted an upload. */
    public static final class Reason {
        private Reason() {}
        public static final int OK = 0, DISABLED = 1, BAD_REQUEST = 2, BUSY = 3, RATE = 4, QUOTA = 5, UNAUTHORIZED = 6, HAVE = 7, NOT_BETTER = 8, INVALID = 9, BANNED = 10, TIMEOUT = 11, THIRD_PARTY_OFF = 12, DONE = 13;
        public static String name(int reason) {
            return switch (reason) {
                case OK -> "ok"; case DISABLED -> "relay disabled"; case BAD_REQUEST -> "bad request"; case BUSY -> "server busy"; case RATE -> "too frequent"; case QUOTA -> "quota used up";
                case UNAUTHORIZED -> "nobody here uses that Roblox account"; case HAVE -> "already stored"; case NOT_BETTER -> "server has an equal or richer bundle"; case INVALID -> "bundle rejected";
                case BANNED -> "uploads paused after rejected bundles"; case TIMEOUT -> "upload stalled"; case THIRD_PARTY_OFF -> "third-party uploads are off"; case DONE -> "stored"; default -> "refused (" + reason + ")";
            };
        }
    }
}
