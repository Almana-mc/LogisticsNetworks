package me.almana.logisticsnetworks.data;

import net.minecraft.core.GlobalPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

// Channel -1 means whole node
public record NetworkProblem(Tab tab, UUID nodeId, Optional<GlobalPos> pos, Component block, String label,
        int channel, Component text, List<NetworkFix.Key> fixes, Optional<Question> question) {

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

    // Only the player can decide
    public record Question(Optional<Component> change, String label) {
        private static void write(RegistryFriendlyByteBuf buf, Question question) {
            ComponentSerialization.OPTIONAL_STREAM_CODEC.encode(buf, question.change);
            buf.writeUtf(question.label, 64);
        }

        private static Question read(RegistryFriendlyByteBuf buf) {
            return new Question(ComponentSerialization.OPTIONAL_STREAM_CODEC.decode(buf), buf.readUtf(64));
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
        NetworkFix.Key.LIST_CODEC.encode(buf, problem.fixes);
        buf.writeOptional(problem.question, (out, question) -> Question.write(buf, question));
    }

    private static NetworkProblem read(RegistryFriendlyByteBuf buf) {
        return new NetworkProblem(buf.readEnum(Tab.class), buf.readUUID(),
                buf.readOptional(in -> in.readGlobalPos()), ComponentSerialization.STREAM_CODEC.decode(buf),
                buf.readUtf(64), buf.readVarInt() - 1, ComponentSerialization.STREAM_CODEC.decode(buf),
                NetworkFix.Key.LIST_CODEC.decode(buf), buf.readOptional(in -> Question.read(buf)));
    }
}
