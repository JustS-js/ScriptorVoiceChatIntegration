package fun.justs;

import com.ssblur.scriptor.data.saved_data.DictionarySavedData;
import fun.justs.command.ScriptorVoiceCommand;
import fun.justs.config.PhoneticProfile;
import fun.justs.config.PlayerTriggers;
import fun.justs.speech.MuteVoice;
import fun.justs.speech.SpeechEngine;
import fun.justs.util.SpellMatcher;
import fun.justs.util.UtteranceCollector;
import fun.justs.config.VoiceConfig;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ScriptorVoiceChatIntegration implements ModInitializer {
	public static final String MOD_ID = "scriptor_voice";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static VoiceConfig config;
	private static @Nullable MinecraftServer server;
	private static @Nullable SpeechEngine engine;
	private static @Nullable PhoneticProfile language;
	private static final UtteranceCollector collector = new UtteranceCollector();
	private static final MuteVoice muteVoice = new MuteVoice();

	@Override
	public void onInitialize() {
		config = VoiceConfig.load(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID + ".json"));

		PlayerTriggers.init();

		ServerLifecycleEvents.SERVER_STARTED.register(s -> {
			server = s;
			language = PhoneticProfile.load(FabricLoader.getInstance().getConfigDir().resolve(MOD_ID).resolve("languages"), config.language);
			engine =  language == null ? null : SpeechEngine.tryStart(config);   // null if no model found
			if (engine != null) {
				var same = SpellMatcher.homophones(DictionarySavedData.computeIfAbsent(s.overworld()).getWords().values(), language);
				if (!same.isEmpty())
					LOGGER.warn("Words from dictionary that can't be distinguished by sound ({}): {}", same.size(), same.values());
			}
		});

		ServerLifecycleEvents.SERVER_STOPPING.register(s -> {
			collector.clear();
			muteVoice.clear();
			if (engine != null) engine.close();
			engine = null;
			server = null;
			language = null;
		});

		ServerTickEvents.END_SERVER_TICK.register(s -> {
			collector.tick(s);
			muteVoice.tick(s);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, s) -> {
			collector.forget(handler.getPlayer().getUUID());
			muteVoice.forget(handler.getPlayer().getUUID());
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, ctx, env) -> ScriptorVoiceCommand.register(dispatcher));

		LOGGER.info("Scriptor Voice Chat Integration loaded!");
	}

	public static VoiceConfig config() { return config; }
	public static @Nullable MinecraftServer server() { return server; }
	public static @Nullable SpeechEngine engine() { return engine; }
	public static @Nullable PhoneticProfile language() { return language; }
	public static UtteranceCollector collector() { return collector; }
	public static MuteVoice muteVoice() { return muteVoice; }
}
