package io.github.dwwlsm.sablebutcheropt.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Zero-dependency TOML boolean reader used at earliest Mixin plugin bootstrap
 * before NeoForge's ModConfigSpec is initialized.
 */
public final class BootConfigReader {
    private BootConfigReader() {
    }

    public static boolean readBoolean(Path configPath, String key, boolean defaultValue) {
        if (configPath == null || key == null || !Files.isRegularFile(configPath)) {
            return defaultValue;
        }
        try {
            List<String> lines = Files.readAllLines(configPath, StandardCharsets.UTF_8);
            return parseBoolean(lines, key, defaultValue);
        } catch (IOException | RuntimeException ignored) {
            return defaultValue;
        }
    }

    public static boolean parseBoolean(List<String> lines, String key, boolean defaultValue) {
        if (lines == null || key == null) {
            return defaultValue;
        }
        for (String rawLine : lines) {
            if (rawLine == null) {
                continue;
            }
            String line = stripComment(rawLine).trim();
            if (line.isEmpty() || line.startsWith("[")) {
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String parsedKey = line.substring(0, eq).trim();
            if (!parsedKey.equals(key)) {
                continue;
            }
            String value = line.substring(eq + 1).trim();
            if ("true".equalsIgnoreCase(value)) {
                return true;
            }
            if ("false".equalsIgnoreCase(value)) {
                return false;
            }
            return defaultValue;
        }
        return defaultValue;
    }

    private static String stripComment(String line) {
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\' && inDoubleQuotes && i + 1 < line.length()) {
                i++;
                continue;
            }
            if (c == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
            } else if (c == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
            } else if (c == '#' && !inSingleQuotes && !inDoubleQuotes) {
                return line.substring(0, i);
            }
        }
        return line;
    }
}
