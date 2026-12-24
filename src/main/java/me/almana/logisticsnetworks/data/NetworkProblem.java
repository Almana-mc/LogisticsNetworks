package me.almana.logisticsnetworks.data;

import net.minecraft.core.GlobalPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;

import java.util.Optional;
import java.util.UUID;

// Channel -1 means whole node
public record NetworkProblem(Tab tab, UUID nodeId, Optional<GlobalPos> pos, Component block, String label,
        int channel, Component text) {

    public enum Tab { PROBLEM, WAITING, UNLOADED }

    // Item names carry own colors
    public enum Mark {
        BAD, GOOD, TAG, NAME, POS;

        public Component on(Component text) {
            return Component.empty().append(text).withStyle(style -> style.withInsertion(name()));
        }

        public Component on(String text) {
            return on(Component.literal(text));
        }
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, NetworkProblem> STREAM_CODEC =
            StreamCodec.of(NetworkProblem::write, NetworkProblem::read);

    private static void write(RegistryFriendlyByteBuf buf, NetworkProblem problem) {
        buf.writeEnum(problem.tab);
        buf.writeUUID(problem.nodeId);
        buf.writeOptional(problem.pos, (out, pos) -> out.writeGlobalPos(pos));
        ComponentSerialization.STREAM_CODEC.encode(buf, problem.block);
        buf.writeUtf(problem.label, 64);
        buf.writeVarInt(problem.channel + 1);
        ComponentSerialization.STREAM_CODEC.encode(buf, problem.text);
    }

    private static NetworkProblem read(RegistryFriendlyByteBuf buf) {
        return new NetworkProblem(buf.readEnum(Tab.class), buf.readUUID(),
                buf.readOptional(in -> in.readGlobalPos()), ComponentSerialization.STREAM_CODEC.decode(buf),
                buf.readUtf(64), buf.readVarInt() - 1, ComponentSerialization.STREAM_CODEC.decode(buf));
    }
}
