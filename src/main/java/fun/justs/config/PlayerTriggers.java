package fun.justs.config;

import com.mojang.serialization.Codec;
import fun.justs.ScriptorVoiceChatIntegration;
import fun.justs.util.CastTrigger;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;

public final class PlayerTriggers {
    private PlayerTriggers() {}

    public static void init() {}

    private static final Codec<Set<CastTrigger>> CODEC = Codec.STRING.listOf().xmap(
            names -> copy(names.stream().map(CastTrigger::byId).filter(Objects::nonNull).toList()),
            set -> set.stream().map(t -> t.id).toList());

    public static final AttachmentType<Set<CastTrigger>> TYPE = AttachmentRegistry.create(
            ResourceLocation.fromNamespaceAndPath(ScriptorVoiceChatIntegration.MOD_ID, "triggers"),
            b -> b.persistent(CODEC).copyOnDeath());

    public static Set<CastTrigger> chosen(ServerPlayer p) { return p.getAttached(TYPE); }

    public static boolean choiceEnabled(VoiceConfig cfg) { return !cfg.playerTriggers.isEmpty(); }

    public static Set<CastTrigger> effective(ServerPlayer p, VoiceConfig cfg) {
        Set<CastTrigger> chosen = chosen(p);
        if (chosen == null || !choiceEnabled(cfg)) return cfg.triggers;
        Set<CastTrigger> s = copy(chosen);
        s.retainAll(cfg.playerTriggers);
        return s;
    }

    public static void set(ServerPlayer p, Collection<CastTrigger> t) { p.setAttached(TYPE, copy(t)); }
    public static void reset(ServerPlayer p) { p.removeAttached(TYPE); }

    public static Set<CastTrigger> base(ServerPlayer p, VoiceConfig cfg) {
        Set<CastTrigger> chosen = chosen(p);
        if (chosen != null) return copy(chosen);
        Set<CastTrigger> s = copy(cfg.triggers);
        s.retainAll(cfg.playerTriggers);
        return s;
    }

    private static Set<CastTrigger> copy(Collection<CastTrigger> c) {
        return c.isEmpty() ? EnumSet.noneOf(CastTrigger.class) : EnumSet.copyOf(c);
    }

    public static List<CastTrigger> sorted(Collection<CastTrigger> c) { return List.copyOf(copy(c)); }
}
