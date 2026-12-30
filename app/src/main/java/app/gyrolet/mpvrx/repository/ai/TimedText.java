package app.gyrolet.mpvrx.repository.ai;

import java.util.Locale;

final class TimedText {
    private int index;
    private final boolean lyrics;
    private final StringBuilder text = new StringBuilder();

    TimedText(boolean lyrics) {
        this.lyrics = lyrics;
    }

    private static String stamp(long cs) {
        return String.format(Locale.ROOT, "%02d:%02d:%02d,%03d",
            cs / 360000, cs / 6000 % 60, cs / 100 % 60, cs % 100 * 10);
    }

    void append(String segments, long offset, long duration) {
        for (String line : segments.split("\n")) {
            String[] parts = line.split("\t", 3);
            if (parts.length != 3) continue;
            long start = offset + Math.max(0, Long.parseLong(parts[0]));
            long end = offset + Math.min(duration, Long.parseLong(parts[1]));
            String words = parts[2].trim();
            if (end <= start || words.isEmpty()) continue;
            if (lyrics) {
                text.append(String.format(Locale.ROOT, "[%02d:%02d.%02d]",
                    start / 6000, start / 100 % 60, start % 100));
            } else {
                text.append(++index).append("\n").append(stamp(start))
                    .append(" --> ").append(stamp(end)).append("\n");
            }
            text.append(words).append(lyrics ? "\n" : "\n\n");
        }
    }

    @Override public String toString() { return text.toString(); }
}
