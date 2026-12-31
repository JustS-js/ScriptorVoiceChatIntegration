package fun.justs.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import fun.justs.ScriptorVoiceChatIntegration;
import fun.justs.speech.impl.VoskBackend;
import fun.justs.util.CastTrigger;
import fun.justs.util.KnownWords;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class VoiceConfig {
    // add your engine configs as fields
    public Vosk vosk = new Vosk();

    // choose base language and engine
    public String language = "en";
    public String engine = VoskBackend.ID;

    // other handy settings
    public int workerThreads = 2;
    public int maxQueuedUtterances = 8;
    public int silenceMs = 400;
    public int maxUtteranceMs = 12_000;
    public int alternatives = 10;
    public Set<CastTrigger> triggers = EnumSet.of(CastTrigger.HOLDING_FOCUS);
    public Set<CastTrigger> playerTriggers = EnumSet.of(CastTrigger.HOLDING_FOCUS, CastTrigger.SNEAKING, CastTrigger.WHISPERING);
    public enum KnownWordsMode { OFF, PREFER, ONLY }
    public KnownWordsMode knownWords = KnownWordsMode.PREFER;
    public double unknownWordPenalty = 1.0;
    public Set<KnownWords.Source> knownWordSources = EnumSet.allOf(KnownWords.Source.class);
    public ActionBarMode actionBar = ActionBarMode.SHOW;
    public enum ActionBarMode { EMPTY, SHOW, DEBUG }

    public enum MuteVoiceMode { NONE, SILENT, MUFFLED }
    public MuteVoiceMode muteVoice = MuteVoiceMode.NONE;

    public static final class Muffle {
        public double cutoffHz = 350;
        public int passes = 4;
        public double volume = 1.5;
    }
    public Muffle muffle = new Muffle();

    public Matcher matcher = new Matcher();

    public static final class Matcher {
        public double wordPenalty = 0.3;
        public double maxErrorPerChar = 0.35;
        public int slack = 2;
        public double nearCost = 0.4;
    }

    // an example of engine config
    public static final class Vosk {
        public Map<String, String> models = new LinkedHashMap<>(Map.of(
                "ru", "config/scriptor_voice/vosk-model-small-ru-0.22",
                "en", "config/scriptor_voice/vosk-model-small-en-us-0.15"));
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static VoiceConfig load(Path file) {
        VoiceConfig cfg = new VoiceConfig();
        try {
            if (Files.exists(file)) cfg = GSON.fromJson(Files.readString(file), VoiceConfig.class);
            if (cfg == null) cfg = new VoiceConfig();
            cfg.sanitize();
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(cfg));
        } catch (IOException | RuntimeException e) {
            ScriptorVoiceChatIntegration.LOGGER.error("Could not load config in {}; loading base values.", file, e);
            cfg = new VoiceConfig();
        }
        return cfg;
    }

    void sanitize() {
        VoiceConfig d = new VoiceConfig();
        if (language == null || language.isBlank()) language = d.language;
        if (engine == null || engine.isBlank()) engine = d.engine;
        if (vosk == null) vosk = d.vosk;
        if (vosk.models == null) vosk.models = d.vosk.models;
        vosk.models.entrySet().removeIf(e -> e.getKey() == null || e.getValue() == null);

        workerThreads = Math.clamp(workerThreads, 1, 64);
        maxQueuedUtterances = Math.clamp(maxQueuedUtterances, 1, 1000);   // the queue allocates this many slots right away
        silenceMs = Math.clamp(silenceMs, 50, 5_000);
        maxUtteranceMs = Math.clamp(maxUtteranceMs, 500, 60_000);
        alternatives = Math.clamp(alternatives, 0, 100);

        if (matcher == null) matcher = d.matcher;
        matcher.wordPenalty = finite(matcher.wordPenalty, d.matcher.wordPenalty, 0, 100);
        matcher.maxErrorPerChar = finite(matcher.maxErrorPerChar, d.matcher.maxErrorPerChar, 0, 100);
        matcher.slack = Math.clamp(matcher.slack, 0, 50);
        matcher.nearCost = finite(matcher.nearCost, d.matcher.nearCost, 0, 100);

        triggers = enumSet(triggers, CastTrigger.class);
        playerTriggers = enumSet(playerTriggers, CastTrigger.class);
        if (knownWords == null) knownWords = d.knownWords;
        unknownWordPenalty = finite(unknownWordPenalty, d.unknownWordPenalty, 0, 100);
        knownWordSources = enumSet(knownWordSources, KnownWords.Source.class);
        if (actionBar == null) actionBar = d.actionBar;

        if (muteVoice == null) muteVoice = d.muteVoice;
        if (muffle == null) muffle = d.muffle;
        muffle.cutoffHz = finite(muffle.cutoffHz, d.muffle.cutoffHz, 20, 20_000);
        muffle.passes = Math.clamp(muffle.passes, 1, 16);
        muffle.volume = finite(muffle.volume, d.muffle.volume, 0, 10);
    }

    private static double finite(double v, double def, double min, double max) {
        return Double.isFinite(v) ? Math.clamp(v, min, max) : def;
    }

    private static <E extends Enum<E>> Set<E> enumSet(@Nullable Set<E> s, Class<E> type) {
        Set<E> out = EnumSet.noneOf(type);
        if (s != null) for (E e : s) if (e != null) out.add(e);
        return out;
    }
}
