package fun.justs.speech.impl;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import fun.justs.ScriptorVoiceChatIntegration;
import fun.justs.speech.SpeechBackend;
import fun.justs.config.VoiceConfig;
import org.jetbrains.annotations.Nullable;
import org.vosk.LibVosk;
import org.vosk.LogLevel;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

// Russian model
public class VoskBackend implements SpeechBackend {
    public static final String ID = "vosk";

    private static final int CHUNK = SAMPLE_RATE / 10;

    private final Model model;

    private VoskBackend(Model model) {
        this.model = model;
    }

    public static @Nullable SpeechBackend create(VoiceConfig config) throws IOException {
        String path = config.vosk.models.get(config.language);
        if (path == null) {
            ScriptorVoiceChatIntegration.LOGGER.warn("There is no model in vosk.models for \"{}\" language: voice cast disabled", config.language);
            return null;
        }
        Path dir = Path.of(path);
        if (!Files.isDirectory(dir)) {
            ScriptorVoiceChatIntegration.LOGGER.warn("There is no Vosk model in {} for \"{}\": voice cast disabled. Download model from alphacephei.com/vosk/models and unzip here.", dir.toAbsolutePath(), config.language);
            return null;
        }
        LibVosk.setLogLevel(LogLevel.WARNINGS);
        long t = System.nanoTime();
        Model model = new Model(dir.toString());
        ScriptorVoiceChatIntegration.LOGGER.info("Vosk model loaded in {} ms", (System.nanoTime() - t) / 1_000_000);
        return new VoskBackend(model);
    }

    @Override
    public List<String> recognize(short[] pcm16k, int maxAlternatives) throws IOException {
        return recognize(model, pcm16k, maxAlternatives);
    }


    static List<String>  recognize(Model model, short[] pcm16k, int alternatives) throws IOException {
        List<List<String>> segments = new ArrayList<>();
        try (Recognizer rec = new Recognizer(model, SAMPLE_RATE)) {
            rec.setMaxAlternatives(Math.max(0, alternatives));
            short[] buf = new short[CHUNK];
            for (int off = 0; off < pcm16k.length; off += CHUNK) {
                if (Thread.currentThread().isInterrupted()) return List.of();
                int n = Math.min(CHUNK, pcm16k.length - off);
                System.arraycopy(pcm16k, off, buf, 0, n);
                if (rec.acceptWaveForm(buf, n)) addSegment(segments, rec.getResult());
            }
            addSegment(segments, rec.getFinalResult());
        }
        if (segments.isEmpty()) return List.of();

        int count = segments.stream().mapToInt(List::size).max().orElse(0);
        Set<String> out = new LinkedHashSet<>();
        for (int i = 0; i < count; i++) {
            StringBuilder sb = new StringBuilder();
            for (List<String> seg : segments) {
                if (!sb.isEmpty()) sb.append(' ');
                sb.append(seg.get(Math.min(i, seg.size() - 1)));
            }
            out.add(sb.toString());
        }
        return List.copyOf(out);
    }

    private static void addSegment(List<List<String>> segments, String json) {
        JsonObject root = JsonParser.parseString(SpeechBackend.fixDecimalComma(json)).getAsJsonObject();
        List<String> texts = new ArrayList<>();
        if (root.has("alternatives")) {
            for (JsonElement alt : root.getAsJsonArray("alternatives")) {
                JsonElement text = alt.getAsJsonObject().get("text");
                if (text != null) texts.add(text.getAsString().trim());
            }
        } else if (root.has("text")) {
            texts.add(root.get("text").getAsString().trim());
        }
        texts.removeIf(String::isEmpty);
        if (!texts.isEmpty()) segments.add(texts);
    }

    @Override
    public void close() {
        model.close();
    }
}
