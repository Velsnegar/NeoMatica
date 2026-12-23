package com.github.lunatrius.schematica.supply;

import com.github.lunatrius.schematica.Schematica;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Packets for supply chests. Optional, so that both sides can still play with someone who lacks the mod. */
public final class SupplyNetwork {
    private static final StreamCodec<RegistryFriendlyByteBuf, Item> ITEM = ByteBufCodecs.registry(Registries.ITEM);
    /** The same as for /tp. */
    public static final int TELEPORT_PERMISSION = 2;
    /** Set by the client. */
    public static Consumer<Status> statusHandler = status -> {};

    private SupplyNetwork() {}

    /** Links the chest, or unlinks it if it was linked. */
    public record Toggle(BlockPos pos) implements CustomPacketPayload {
        public static final Type<Toggle> TYPE = payloadType("supply_toggle");
        static final StreamCodec<ByteBuf, Toggle> CODEC = BlockPos.STREAM_CODEC.map(Toggle::new, Toggle::pos);

        @Override
        public Type<Toggle> type() {
            return TYPE;
        }
    }

    /** Asks for a {@link Status}. */
    public record Query() implements CustomPacketPayload {
        public static final Type<Query> TYPE = payloadType("supply_query");
        static final StreamCodec<ByteBuf, Query> CODEC = StreamCodec.unit(new Query());

        @Override
        public Type<Query> type() {
            return TYPE;
        }
    }

    /** Asks for up to one stack to be moved into the player's inventory. */
    public record Take(Item item) implements CustomPacketPayload {
        public static final Type<Take> TYPE = payloadType("supply_take");
        static final StreamCodec<RegistryFriendlyByteBuf, Take> CODEC = ITEM.map(Take::new, Take::item);

        @Override
        public Type<Take> type() {
            return TYPE;
        }
    }

    /** Asks to be teleported to a linked chest. */
    public record Teleport(BlockPos pos) implements CustomPacketPayload {
        public static final Type<Teleport> TYPE = payloadType("supply_teleport");
        static final StreamCodec<ByteBuf, Teleport> CODEC = BlockPos.STREAM_CODEC.map(Teleport::new, Teleport::pos);

        @Override
        public Type<Teleport> type() {
            return TYPE;
        }
    }

    /** The linked chests of this dimension, and what those in range contain. */
    public record Status(List<BlockPos> chests, Map<Item, Integer> items) implements CustomPacketPayload {
        public static final Type<Status> TYPE = payloadType("supply_status");
        static final StreamCodec<RegistryFriendlyByteBuf, Status> CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list()), Status::chests,
                ByteBufCodecs.map(HashMap::new, ITEM, ByteBufCodecs.VAR_INT), Status::items, Status::new);

        @Override
        public Type<Status> type() {
            return TYPE;
        }
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> payloadType(final String name) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Schematica.MODID, name));
    }

    public static void register(final RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional()
                .playToServer(Toggle.TYPE, Toggle.CODEC, (payload, context) -> SupplyChests.toggle((ServerPlayer) context.player(), payload.pos()))
                .playToServer(Query.TYPE, Query.CODEC, (payload, context) -> SupplyChests.query((ServerPlayer) context.player()))
                .playToServer(Take.TYPE, Take.CODEC, (payload, context) -> SupplyChests.take((ServerPlayer) context.player(), payload.item()))
                .playToServer(Teleport.TYPE, Teleport.CODEC, (payload, context) -> SupplyChests.teleport((ServerPlayer) context.player(), payload.pos()))
                .playToClient(Status.TYPE, Status.CODEC, (payload, context) -> statusHandler.accept(payload));
    }
}
