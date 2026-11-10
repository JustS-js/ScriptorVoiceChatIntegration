package fun.justs.util;

import com.ssblur.scriptor.data.saved_data.DictionarySavedData;
import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import fun.justs.ScriptorVoiceChatIntegration;
import fun.justs.ScriptorVoiceChatPlugin;
import fun.justs.config.PhoneticProfile;
import fun.justs.config.PlayerTriggers;
import fun.justs.config.VoiceConfig;
import fun.justs.speech.SpeechBackend;
import fun.justs.speech.SpeechEngine;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class UtteranceCollector {

    public static final int SAMPLE_RATE = SpeechBackend.SAMPLE_RATE;;
    private static final int DOWNSAMPLE = 3;

    private volatile Set<UUID> listening = Set.of();
    private final Map<UUID, Session> sessions = new ConcurrentHashMap<>();

    private volatile Set<UUID> whisperers = Set.of();

    private static final class Session {
        final OpusDecoder decoder;
        short[] pcm = new short[SAMPLE_RATE * 3];
        int length;
        long lastPacketNanos;

        Session(OpusDecoder decoder) { this.decoder = decoder; }

        synchronized void append(short[] frame48k) {
            int n = frame48k.length / DOWNSAMPLE;
            if (length + n > pcm.length) pcm = Arrays.copyOf(pcm, Math.max(pcm.length * 2, length + n));
            for (int i = 0; i < n; i++) {
                int j = i * DOWNSAMPLE;
                pcm[length + i] = (short) ((frame48k[j] + frame48k[j + 1] + frame48k[j + 2]) / 3);
            }
            length += n;
            lastPacketNanos = System.nanoTime();
        }

        synchronized short[] take() { return Arrays.copyOf(pcm, length); }
    }

    public void onPacket(MicrophonePacketEvent event) {
        VoicechatConnection sender = event.getSenderConnection();
        VoicechatApi api = ScriptorVoiceChatPlugin.api();
        if (sender == null || api == null || ScriptorVoiceChatIntegration.engine() == null) return;

        UUID id = sender.getPlayer().getUuid();
        Session session = sessions.get(id);
        if (session == null) {
            boolean whisperOk = whisperers.contains(id) && event.getPacket().isWhispering();
            if (!whisperOk && !listening.contains(id)) return;
            session = sessions.computeIfAbsent(id, k -> new Session(api.createDecoder()));
        }
        byte[] opus = event.getPacket().getOpusEncodedData();
        if (opus == null || opus.length == 0) return;
        session.append(session.decoder.decode(opus));
    }

    public void tick(MinecraftServer server) {
        VoiceConfig cfg = ScriptorVoiceChatIntegration.config();
        Set<UUID> now = new HashSet<>();
        Set<UUID> whisper = new HashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Set<CastTrigger> triggers = PlayerTriggers.effective(p, cfg);
            if (triggers.contains(CastTrigger.WHISPERING)) whisper.add(p.getUUID());
            for (CastTrigger t : triggers) {
                if (t.test(p)) { now.add(p.getUUID()); break; }
            }
        }
        listening = now;
        whisperers = whisper;

        long silence = cfg.silenceMs * 1_000_000L;
        int maxSamples = cfg.maxUtteranceMs * (SAMPLE_RATE / 1000);
        long t = System.nanoTime();
        for (Iterator<Map.Entry<UUID, Session>> it = sessions.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Session> e = it.next();
            Session s = e.getValue();
            boolean done;
            synchronized (s) { done = t - s.lastPacketNanos > silence || s.length >= maxSamples; }
            if (!done) continue;
            it.remove();
            short[] pcm = s.take();
            s.decoder.close();
            submit(server, e.getKey(), pcm);
        }
    }

    private void submit(MinecraftServer server, UUID id, short[] pcm) {
        SpeechEngine engine = ScriptorVoiceChatIntegration.engine();
        PhoneticProfile language = ScriptorVoiceChatIntegration.language();
        if (engine == null || pcm.length < SAMPLE_RATE / 5) return;
        ServerPlayer player = server.getPlayerList().getPlayer(id);
        if (player == null) return;
        VoiceConfig cfg = ScriptorVoiceChatIntegration.config();
        SpellMatcher.Vocabulary vocabulary =
                SpellCaster.vocabulary(player, DictionarySavedData.computeIfAbsent(player.serverLevel()), cfg);
        engine.recognizeAsFuture(pcm)
                .thenApply(alternatives -> new Heard(alternatives, SpellMatcher.rank(alternatives, vocabulary, language, cfg)))
                .whenComplete((heard, error) -> server.execute(() -> {
                    if (error != null) {
                        Throwable cause = error instanceof java.util.concurrent.CompletionException ? error.getCause() : error;
                        ServerPlayer p = server.getPlayerList().getPlayer(id);
                        if (p != null) p.displayClientMessage(Component.translatableWithFallback("message.scriptor_voice.overloaded", "Your voice falters: too many spells at once"), true);
                        if (!(cause instanceof SpeechEngine.QueueFullException))
                            ScriptorVoiceChatIntegration.LOGGER.warn("Recognition failed", cause);
                        return;
                    }
                    SpellCaster.handle(server, id, heard.alternatives(), heard.ranked());
                }));
    }

    private record Heard(List<String> alternatives, List<SpellMatcher.Match> ranked) {}

    public void forget(UUID id) {
        Session s = sessions.remove(id);
        if (s != null) s.decoder.close();
    }

    public void clear() {
        sessions.values().forEach(s -> s.decoder.close());
        sessions.clear();
    }

    public int activeSessions() { return sessions.size(); }
}
