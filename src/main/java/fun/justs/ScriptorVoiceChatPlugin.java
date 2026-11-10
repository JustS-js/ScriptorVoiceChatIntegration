package fun.justs;

import de.maxhenkel.voicechat.api.VoicechatApi;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import org.jetbrains.annotations.Nullable;

public final class ScriptorVoiceChatPlugin implements VoicechatPlugin {
    private static @Nullable VoicechatApi api;

    @Override
    public String getPluginId() {
        return ScriptorVoiceChatIntegration.MOD_ID;
    }

    @Override
    public void initialize(VoicechatApi voicechatApi) {
        api = voicechatApi;
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(MicrophonePacketEvent.class, e -> {
            ScriptorVoiceChatIntegration.collector().onPacket(e);
            ScriptorVoiceChatIntegration.muteVoice().onMicrophone(e);
        });
        ScriptorVoiceChatIntegration.muteVoice().register(registration);
    }

    public static @Nullable VoicechatApi api() {
        return api;
    }
}
