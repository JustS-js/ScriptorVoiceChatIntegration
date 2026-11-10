package fun.justs.speech;

import fun.justs.ScriptorVoiceChatIntegration;
import fun.justs.config.VoiceConfig;
import fun.justs.speech.impl.VoskBackend;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class SpeechBackends {
    @FunctionalInterface
    public interface Factory {
        @Nullable SpeechBackend create(VoiceConfig config) throws Exception;
    }

    private static final Map<String, Factory> FACTORIES = new ConcurrentHashMap<>();

    static {
        register(VoskBackend.ID, VoskBackend::create);
    }

    private SpeechBackends() {}

    public static void register(String id, Factory factory) {
        if (FACTORIES.putIfAbsent(id, factory) != null)
            throw new IllegalArgumentException("Backend with id \"" + id + "\" was already registered");
    }

    public static @Nullable SpeechBackend create(VoiceConfig config) {
        Factory factory = FACTORIES.get(config.engine);
        if (factory == null) {
            ScriptorVoiceChatIntegration.LOGGER.error("Unsupported engine \"{}\", supported: {}. Voice cast disabled.",
                    config.engine, FACTORIES.keySet());
            return null;
        }
        try {
            return factory.create(config);
        } catch (Throwable e) {
            ScriptorVoiceChatIntegration.LOGGER.error("Engine \"{}\" did not start: voice cast disabled", config.engine, e);
            return null;
        }
    }
}
