package fun.justs.config;

import com.google.gson.Gson;
import fun.justs.ScriptorVoiceChatIntegration;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class PhoneticProfile {
    static final class Data {
        String description = "";
        List<List<String>> rules = new ArrayList<>();
        String letters = "";
        boolean collapseRepeats = true;
        List<String> nearGroups = new ArrayList<>();
    }

    private static final Gson GSON = new Gson();

    public final String id;
    private final String[][] rules;
    private final String letters;
    private final boolean collapseRepeats;
    private final String[] nearGroups;

    PhoneticProfile(String id, Data d) {
        this.id = id;
        this.rules = d.rules.stream()
                .filter(r -> r.size() == 2 && !r.get(0).isEmpty())
                .map(r -> new String[]{r.get(0).toLowerCase(Locale.ROOT), r.get(1).toLowerCase(Locale.ROOT)})
                .toArray(String[][]::new);
        this.letters = d.letters.toLowerCase(Locale.ROOT);
        this.collapseRepeats = d.collapseRepeats;
        this.nearGroups = d.nearGroups.stream().map(s -> s.toLowerCase(Locale.ROOT)).toArray(String[]::new);
    }

    public static @Nullable PhoneticProfile load(Path dir, String id) {
        Path file = dir.resolve(id + ".json");
        try {
            if (!Files.exists(file)) {
                try (InputStream in = PhoneticProfile.class.getResourceAsStream("/scriptor_voice/languages/" + id + ".json")) {
                    if (in == null) {
                        ScriptorVoiceChatIntegration.LOGGER.error("No phonetic profile for {}: voice casting disabled", file.toAbsolutePath());
                        return null;
                    }
                    Files.createDirectories(dir);
                    Files.copy(in, file);
                }
            }
            Data d = GSON.fromJson(Files.readString(file), Data.class);
            if (d == null || d.letters.isEmpty()) throw new IOException("empty profile or no letters field");
            return new PhoneticProfile(id, d);
        } catch (IOException | RuntimeException e) {
            ScriptorVoiceChatIntegration.LOGGER.error("Could not read phonetic profile {}: voice casting disabled", file, e);
            return null;
        }
    }

    public String key(String text) {
        String s = text.toLowerCase(Locale.ROOT);
        for (String[] r : rules) s = s.replace(r[0], r[1]);
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (letters.indexOf(ch) < 0) continue;
            if (collapseRepeats && !sb.isEmpty() && sb.charAt(sb.length() - 1) == ch) continue;
            sb.append(ch);
        }
        return sb.toString();
    }

    public boolean near(char a, char b) {
        for (String g : nearGroups) if (g.indexOf(a) >= 0 && g.indexOf(b) >= 0) return true;
        return false;
    }
}
