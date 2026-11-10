package fun.justs.util;

import com.ssblur.scriptor.data.saved_data.DictionarySavedData;
import com.ssblur.scriptor.events.SpellChat;
import fun.justs.ScriptorVoiceChatIntegration;
import fun.justs.config.VoiceConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class SpellCaster {
    private SpellCaster() {}

    public static void handle(MinecraftServer server, UUID id, List<String> alternatives, List<SpellMatcher.Match> ranked) {
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        if (player == null || !player.isAlive()) return;
        VoiceConfig cfg = ScriptorVoiceChatIntegration.config();
        if (alternatives.isEmpty()) {
            showResult(player, cfg.actionBar, null, null);
            return;
        }
        ServerLevel level = player.serverLevel();
        DictionarySavedData dict = DictionarySavedData.computeIfAbsent(level);

        SpellMatcher.Match m = null;
        for (SpellMatcher.Match r : ranked) {
            if (dict.parse(r.spell()) != null) { m = r; break; }
        }
        showResult(player, cfg.actionBar, alternatives.getFirst(), m);
        if (m == null) return;

        SpellChat.INSTANCE.castFromChat(player, level, m.spell());
    }

    private static void showResult(ServerPlayer player, VoiceConfig.ActionBarMode mode,
                                   @Nullable String heard, SpellMatcher.@Nullable Match match) {
        Component text = switch (mode) {
            case EMPTY -> null;
            case SHOW -> match != null
                    ? Component.literal(match.spell()).withStyle(ChatFormatting.LIGHT_PURPLE)
                    : heard != null ? Component.literal(heard).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC) : null;
            case DEBUG -> heard == null
                    ? Component.translatableWithFallback("message.scriptor_voice.debug.nothing", "Heard nothing")
                    : match == null
                      ? Component.translatableWithFallback("message.scriptor_voice.debug.no_match",
                    "Heard \"%s\": not a spell", heard)
                      : Component.translatableWithFallback("message.scriptor_voice.debug.match",
                    "Heard \"%s\" → %s (error %s)", match.heard(), match.spell(), String.format("%.2f", match.error()));
        };
        if (text != null) player.displayClientMessage(text, true);
    }

    public static SpellMatcher.Vocabulary vocabulary(ServerPlayer player, DictionarySavedData dict, VoiceConfig cfg) {
        Collection<String> all = dict.getWords().values();
        Set<String> known = cfg.knownWords == VoiceConfig.KnownWordsMode.OFF
                ? Set.of()
                : KnownWords.collect(player, all, cfg.knownWordSources);
        return new SpellMatcher.Vocabulary(all, known, cfg.knownWords);
    }
}
