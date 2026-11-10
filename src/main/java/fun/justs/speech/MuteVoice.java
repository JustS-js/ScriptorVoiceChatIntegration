package fun.justs.speech;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.events.*;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.api.opus.OpusEncoder;
import de.maxhenkel.voicechat.api.packets.EntitySoundPacket;
import de.maxhenkel.voicechat.api.packets.LocationalSoundPacket;
import de.maxhenkel.voicechat.api.packets.MicrophonePacket;
import de.maxhenkel.voicechat.api.packets.StaticSoundPacket;
import fun.justs.ScriptorVoiceChatIntegration;
import fun.justs.config.VoiceConfig;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffect;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class MuteVoice {
    private static final ResourceKey<MobEffect> MUTE_KEY =
            ResourceKey.create(Registries.MOB_EFFECT, ResourceLocation.fromNamespaceAndPath("scriptor", "mute"));
    private static final int SAMPLE_RATE = 48_000;
    private static final long RESET_NANOS = 1_000_000_000L;

    private volatile boolean warned;
    private volatile Set<UUID> muted = Set.of();
    private final Map<UUID, Muffler> mufflers = new ConcurrentHashMap<>();
    private @Nullable Holder<MobEffect> muteEffect;

    private static final class Muffler {
        final OpusDecoder decoder;
        final OpusEncoder encoder;
        final double[] stage;
        long lastNanos;
        @Nullable MicrophonePacket current;
        byte @Nullable [] currentOpus;

        Muffler(VoicechatApi api, int passes) {
            decoder = api.createDecoder();
            encoder = api.createEncoder();
            stage = new double[passes];
        }

        void close() {
            decoder.close();
            encoder.close();
        }
    }

    public void tick(MinecraftServer server) {
        if (ScriptorVoiceChatIntegration.config().muteVoice == VoiceConfig.MuteVoiceMode.NONE) {
            if (!muted.isEmpty()) muted = Set.of();
            return;
        }
        Holder<MobEffect> mute = muteEffect();
        if (mute == null) return;
        Set<UUID> now = new HashSet<>();
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (p.hasEffect(mute)) now.add(p.getUUID());
        muted = now.isEmpty() ? Set.of() : now;
    }

    private @Nullable Holder<MobEffect> muteEffect() {
        if (muteEffect == null) {
            Optional<Holder.Reference<MobEffect>> h = BuiltInRegistries.MOB_EFFECT.getHolder(MUTE_KEY);
            if (h.isEmpty()) return null;
            muteEffect = h.get();
        }
        return muteEffect;
    }

    public void forget(UUID id) {
        Muffler m = mufflers.remove(id);
        if (m != null) m.close();
    }

    public void clear() {
        mufflers.values().forEach(Muffler::close);
        mufflers.clear();
        muted = Set.of();
    }

    public void onMicrophone(MicrophonePacketEvent event) {
        VoicechatConnection sender = event.getSenderConnection();
        if (sender == null) return;
        UUID id = sender.getPlayer().getUuid();
        if (!muted.contains(id)) return;

        VoiceConfig cfg = ScriptorVoiceChatIntegration.config();
        switch (cfg.muteVoice) {
            case SILENT -> event.cancel();
            case MUFFLED -> {
                try {
                    prepareMuffled(event, id, cfg);
                } catch (RuntimeException e) {
                    Muffler m = mufflers.get(id);
                    if (m != null) synchronized (m) { m.current = null; m.currentOpus = null; }
                    warnOnce(e);
                }
            }
            default -> {}
        }
    }

    private void prepareMuffled(MicrophonePacketEvent event, UUID id, VoiceConfig cfg) {
        byte[] opus = event.getPacket().getOpusEncodedData();
        if (opus == null || opus.length == 0) return;
        VoicechatApi api = event.getVoicechat();
        int passes = Math.max(1, cfg.muffle.passes);
        Muffler m = mufflers.compute(id, (k, old) -> {
            if (old != null && old.stage.length == passes) return old;
            if (old != null) old.close();
            return new Muffler(api, passes);
        });
        synchronized (m) {
            m.current = null;
            m.currentOpus = null;
            long t = System.nanoTime();
            if (t - m.lastNanos > RESET_NANOS) {
                m.decoder.resetState();
                m.encoder.resetState();
                Arrays.fill(m.stage, 0);
            }
            m.lastNanos = t;
            short[] pcm = m.decoder.decode(opus);
            if (pcm == null || pcm.length == 0) return;
            muffle(pcm, m.stage, cfg.muffle);
            m.current = event.getPacket();
            m.currentOpus = m.encoder.encode(pcm);
        }
    }

    private void warnOnce(RuntimeException e) {
        if (warned) return;
        warned = true;
        ScriptorVoiceChatIntegration.LOGGER.warn("Muffler did not work, the voice will be kept as is", e);
    }

    static void muffle(short[] pcm, double[] stage, VoiceConfig.Muffle cfg) {
        double alpha = 1 - Math.exp(-2 * Math.PI * cfg.cutoffHz / SAMPLE_RATE);
        for (int i = 0; i < pcm.length; i++) {
            double x = pcm[i];
            for (int s = 0; s < stage.length; s++) {
                stage[s] += alpha * (x - stage[s]);
                x = stage[s];
            }
            x *= cfg.volume;
            pcm[i] = (short) Math.clamp(Math.round(x), Short.MIN_VALUE, Short.MAX_VALUE);
        }
    }

    public void onEntitySound(EntitySoundPacketEvent event) {
        Muffled m = replacement(event);
        if (m == null) return;
        try {
            EntitySoundPacket p = event.getPacket();
            EntitySoundPacket out = m.mic().entitySoundPacketBuilder()
                    .entityUuid(p.getEntityUuid())
                    .whispering(p.isWhispering())
                    .distance(p.getDistance())
                    .channelId(p.getChannelId())
                    .category(p.getCategory())
                    .opusEncodedData(m.opus())
                    .build();
            event.getVoicechat().sendEntitySoundPacketTo(event.getReceiverConnection(), out);
            event.cancel();
        } catch (RuntimeException e) {
            warnOnce(e);
        }
    }

    public void onLocationalSound(LocationalSoundPacketEvent event) {
        Muffled m = replacement(event);
        if (m == null) return;
        try {
            LocationalSoundPacket p = event.getPacket();
            LocationalSoundPacket out = m.mic().locationalSoundPacketBuilder()
                    .position(p.getPosition())
                    .distance(p.getDistance())
                    .channelId(p.getChannelId())
                    .category(p.getCategory())
                    .opusEncodedData(m.opus())
                    .build();
            event.getVoicechat().sendLocationalSoundPacketTo(event.getReceiverConnection(), out);
            event.cancel();
        } catch (RuntimeException e) {
            warnOnce(e);
        }
    }

    public void onStaticSound(StaticSoundPacketEvent event) {
        Muffled m = replacement(event);
        if (m == null) return;
        try {
            StaticSoundPacket p = event.getPacket();
            StaticSoundPacket out = m.mic().staticSoundPacketBuilder()
                    .channelId(p.getChannelId())
                    .category(p.getCategory())
                    .opusEncodedData(m.opus())
                    .build();
            event.getVoicechat().sendStaticSoundPacketTo(event.getReceiverConnection(), out);
            event.cancel();
        } catch (RuntimeException e) {
            warnOnce(e);
        }
    }

    private record Muffled(MicrophonePacket mic, byte[] opus) {}

    private @Nullable Muffled replacement(SoundPacketEvent<?> event) {
        if (SoundPacketEvent.SOURCE_PLUGIN.equals(event.getSource())) return null;
        if (ScriptorVoiceChatIntegration.config().muteVoice != VoiceConfig.MuteVoiceMode.MUFFLED) return null;
        VoicechatConnection sender = event.getSenderConnection();
        if (sender == null || event.getReceiverConnection() == null) return null;
        UUID id = sender.getPlayer().getUuid();
        if (!muted.contains(id)) return null;
        Muffler m = mufflers.get(id);
        if (m == null) return null;
        synchronized (m) {
            return m.current == null || m.currentOpus == null ? null : new Muffled(m.current, m.currentOpus);
        }
    }

    public void register(EventRegistration registration) {
        registration.registerEvent(EntitySoundPacketEvent.class, this::onEntitySound);
        registration.registerEvent(LocationalSoundPacketEvent.class, this::onLocationalSound);
        registration.registerEvent(StaticSoundPacketEvent.class, this::onStaticSound);
    }
}
