package fun.justs.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.ssblur.scriptor.data.saved_data.DictionarySavedData;
import fun.justs.ScriptorVoiceChatIntegration;
import fun.justs.config.PhoneticProfile;
import fun.justs.config.PlayerTriggers;
import fun.justs.config.VoiceConfig;
import fun.justs.util.CastTrigger;
import fun.justs.util.KnownWords;
import fun.justs.speech.SpeechEngine;
import fun.justs.util.SpellCaster;
import fun.justs.util.SpellMatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

public class ScriptorVoiceCommand {
    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("scriptorvoice")
                .then(triggers())
                .then(Commands.literal("status").requires(s -> s.hasPermission(2)).executes(ScriptorVoiceCommand::status))
                .then(Commands.literal("known").requires(s -> s.hasPermission(2)).executes(ScriptorVoiceCommand::known))
                .then(Commands.literal("match").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("text", StringArgumentType.greedyString()).executes(ScriptorVoiceCommand::match))));
    }

    public static int status(CommandContext<CommandSourceStack> ctx) {
        SpeechEngine e = ScriptorVoiceChatIntegration.engine();
        ctx.getSource().sendSuccess(() -> e == null
                ? Component.translatableWithFallback("command.scriptor_voice.status.no_model",
                "Speech model is not loaded (see the server log)")
                : Component.translatableWithFallback("command.scriptor_voice.status",
                "Listening: %s, recognizing: %s, queued: %s",
                ScriptorVoiceChatIntegration.collector().activeSessions(), e.running(), e.queued()), false);
        return 1;
    }

    public static int known(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        DictionarySavedData dict = DictionarySavedData.computeIfAbsent(ctx.getSource().getLevel());
        var known = KnownWords.collect(player, dict.getWords().values(), ScriptorVoiceChatIntegration.config().knownWordSources);
        ctx.getSource().sendSuccess(() -> Component.translatableWithFallback("command.scriptor_voice.known",
                "Known words (%s): %s", known.size(), String.join(" ", known)), false);
        return 1;
    }

    public static int match(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        String text = StringArgumentType.getString(ctx, "text");
        DictionarySavedData dict = DictionarySavedData.computeIfAbsent(ctx.getSource().getLevel());
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        PhoneticProfile language = ScriptorVoiceChatIntegration.language();
        SpellMatcher.Match m = language == null ? null : SpellMatcher.match(List.of(text),
                SpellCaster.vocabulary(player, dict, ScriptorVoiceChatIntegration.config()),
                s -> dict.parse(s) != null, language, ScriptorVoiceChatIntegration.config());
        ctx.getSource().sendSuccess(() -> m == null
                ? Component.translatableWithFallback("command.scriptor_voice.match.none",
                "This does not sound like a spell")
                : Component.translatableWithFallback("command.scriptor_voice.match",
                "%s (error %s)", m.spell(), String.format("%.2f", m.cost())), false);
        return 1;
    }

    private static final DynamicCommandExceptionType NOT_ALLOWED = new DynamicCommandExceptionType(name ->
            Component.translatableWithFallback("command.scriptor_voice.triggers.not_allowed",
                    "Unknown or disabled trigger: %s", name));

    private static final SuggestionProvider<CommandSourceStack> ALLOWED = (c, b) ->
            SharedSuggestionProvider.suggest(ScriptorVoiceChatIntegration.config().playerTriggers.stream().map(t -> t.id), b);

    private static ArgumentBuilder<CommandSourceStack, ?> triggers() {
        return Commands.literal("triggers")
                .requires(CommandSourceStack::isPlayer)
                .executes(c -> show(c, null))
                .then(Commands.literal("add").then(arg("trigger").executes(c -> {
                    Set<CastTrigger> s = PlayerTriggers.base(player(c), ScriptorVoiceChatIntegration.config());
                    s.add(parse(c, "trigger"));
                    return change(c, s);
                })))
                .then(Commands.literal("remove").then(arg("trigger").executes(c -> {
                    Set<CastTrigger> s = PlayerTriggers.base(player(c), ScriptorVoiceChatIntegration.config());
                    s.remove(parse(c, "trigger"));
                    return change(c, s);
                })))
                .then(Commands.literal("set").then(setChain(1)))
                .then(Commands.literal("off").executes(c -> change(c, EnumSet.noneOf(CastTrigger.class))))
                .then(Commands.literal("reset").executes(c -> {
                    if (!PlayerTriggers.choiceEnabled(ScriptorVoiceChatIntegration.config())) return disabled(c);
                    PlayerTriggers.reset(player(c));
                    return show(c, Header.RESET);
                }));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> setChain(int i) {
        RequiredArgumentBuilder<CommandSourceStack, String> a = arg("trigger" + i).executes(c -> {
            Set<CastTrigger> s = EnumSet.noneOf(CastTrigger.class);
            for (int k = 1; k <= i; k++) s.add(parse(c, "trigger" + k));
            return change(c, s);
        });
        return i < CastTrigger.values().length ? a.then(setChain(i + 1)) : a;
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> arg(String name) {
        return Commands.argument(name, StringArgumentType.word()).suggests(ALLOWED);
    }

    private static CastTrigger parse(CommandContext<CommandSourceStack> c, String name) throws CommandSyntaxException {
        String raw = StringArgumentType.getString(c, name);
        CastTrigger t = CastTrigger.byId(raw);
        if (t == null || !ScriptorVoiceChatIntegration.config().playerTriggers.contains(t)) throw NOT_ALLOWED.create(raw);
        return t;
    }

    private static ServerPlayer player(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return c.getSource().getPlayerOrException();
    }

    private static int change(CommandContext<CommandSourceStack> c, Set<CastTrigger> s) throws CommandSyntaxException {
        if (!PlayerTriggers.choiceEnabled(ScriptorVoiceChatIntegration.config())) return disabled(c);
        PlayerTriggers.set(player(c), s);
        return show(c, Header.SAVED);
    }

    private static int disabled(CommandContext<CommandSourceStack> c) {
        c.getSource().sendFailure(Component.translatableWithFallback("command.scriptor_voice.triggers.disabled",
                "Choosing voice casting triggers is disabled on this server"));
        return 0;
    }

    private enum Header {
        SAVED("command.scriptor_voice.triggers.saved", "Voice casting triggers saved"),
        RESET("command.scriptor_voice.triggers.reset", "Voice casting triggers reset to the server default");

        final String key, fallback;
        Header(String key, String fallback) { this.key = key; this.fallback = fallback; }
    }

    private static int show(CommandContext<CommandSourceStack> c, @Nullable Header header) throws CommandSyntaxException {
        ServerPlayer p = player(c);
        VoiceConfig cfg = ScriptorVoiceChatIntegration.config();
        Set<CastTrigger> now = PlayerTriggers.effective(p, cfg);
        boolean own = PlayerTriggers.chosen(p) != null && PlayerTriggers.choiceEnabled(cfg);

        MutableComponent msg = Component.empty();
        if (header != null) msg.append(Component.translatableWithFallback(header.key, header.fallback)).append("\n");
        if (now.isEmpty())
            msg.append(Component.translatableWithFallback("command.scriptor_voice.triggers.none",
                    "Voice casting is off for you"));
        else if (own)
            msg.append(Component.translatableWithFallback("command.scriptor_voice.triggers.own",
                    "Voice casting listens when any of these holds: %s", names(now, false)));
        else
            msg.append(Component.translatableWithFallback("command.scriptor_voice.triggers.default",
                    "Voice casting listens when any of these holds (server default): %s", names(now, false)));
        if (PlayerTriggers.choiceEnabled(cfg))
            msg.append("\n").append(Component.translatableWithFallback("command.scriptor_voice.triggers.available",
                    "Available: %s. Change with /scriptorvoice triggers add|remove|set|off|reset",
                    names(cfg.playerTriggers, true)));
        c.getSource().sendSuccess(() -> msg, false);
        return 1;
    }

    private static Component names(Collection<CastTrigger> ts, boolean withIds) {
        MutableComponent out = Component.empty();
        boolean first = true;
        for (CastTrigger t : PlayerTriggers.sorted(ts)) {
            if (!first) out.append(", ");
            first = false;
            Component name = Component.translatableWithFallback(t.translationKey(), t.englishName);
            if (withIds) out.append(t.id).append(" (").append(name).append(")");
            else out.append(name);
        }
        return out;
    }
}
