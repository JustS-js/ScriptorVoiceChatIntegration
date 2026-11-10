package fun.justs.speech;

import java.util.List;
import java.util.regex.Pattern;

public interface SpeechBackend extends AutoCloseable {
    int SAMPLE_RATE = 16_000;
    Pattern DECIMAL_COMMA = Pattern.compile("(:\\s*-?\\d+),(\\d+)(?=\\s*[,}\\]])");

    List<String> recognize(short[] pcm16k, int maxAlternatives) throws Exception;

    default int maxConcurrency() {
        return Integer.MAX_VALUE;
    }

    @Override
    void close();

    static String fixDecimalComma(String json) {
        return DECIMAL_COMMA.matcher(json).replaceAll("$1.$2");
    }
}
