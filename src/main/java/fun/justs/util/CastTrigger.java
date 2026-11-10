package fun.justs.util;

import fun.justs.ScriptorVoiceChatIntegration;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

public enum CastTrigger {
    HOLDING_FOCUS("focus", "voice focus in hand"),
    SNEAKING("sneak", "sneaking"),
    WHISPERING("whisper", "whispering in voice chat"),
    ALWAYS("always", "always");

    public final String id;
    public final String englishName;

    public static final TagKey<Item> VOICE_FOCUS =
            TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(ScriptorVoiceChatIntegration.MOD_ID, "voice_focus"));

    CastTrigger(String id, String englishName) { this.id = id; this.englishName = englishName; }

    public boolean test(ServerPlayer player) {
        return switch (this) {
            case HOLDING_FOCUS -> player.getMainHandItem().is(VOICE_FOCUS) || player.getOffhandItem().is(VOICE_FOCUS);
            case SNEAKING -> player.isShiftKeyDown();
            case WHISPERING -> false; // IMPORTANT!! Can't test with player, test this with Whisper Packet from SVC.
            case ALWAYS -> true;
        };
    }

    public static @Nullable CastTrigger byId(String s) {
        for (CastTrigger t : values())
            if (t.id.equalsIgnoreCase(s) || t.name().equalsIgnoreCase(s)) return t;
        return null;
    }

    public String translationKey() { return "trigger.scriptor_voice." + name().toLowerCase(Locale.ROOT); }
}
