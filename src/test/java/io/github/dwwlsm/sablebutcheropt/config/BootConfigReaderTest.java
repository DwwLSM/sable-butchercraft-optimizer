package io.github.dwwlsm.sablebutcheropt.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BootConfigReaderTest {

    @Test
    void returnsDefaultWhenFileMissing(@TempDir Path tempDir) {
        Path missing = tempDir.resolve("sablebutcheropt-common.toml");
        assertFalse(BootConfigReader.readBoolean(missing, "enable_experimental_dim_threading", false));
        assertTrue(BootConfigReader.readBoolean(missing, "enable_experimental_dim_threading", true));
    }

    @Test
    void parsesBooleanIgnoringCommentsAndWhitespace(@TempDir Path tempDir) throws Exception {
        Path cfg = tempDir.resolve("sablebutcheropt-common.toml");
        Files.writeString(cfg, String.join("\n",
                "# Leading comment",
                "# enable_experimental_dim_threading = true",
                "enable_butchercraft_tempt_throttle = true # inline comment",
                "  enable_experimental_dim_threading  =  true   # enable boot gate",
                "tempt_scan_interval_ticks = 10"
        ), StandardCharsets.UTF_8);

        assertTrue(BootConfigReader.readBoolean(cfg, "enable_experimental_dim_threading", false));
        assertTrue(BootConfigReader.readBoolean(cfg, "enable_butchercraft_tempt_throttle", false));
        assertFalse(BootConfigReader.readBoolean(cfg, "debug_log", false));
    }

    @Test
    void malformedValueFallsBackToDefault() {
        List<String> lines = List.of(
                "enable_experimental_dim_threading = maybe",
                "other_flag = false"
        );
        assertFalse(BootConfigReader.parseBoolean(lines, "enable_experimental_dim_threading", false));
        assertTrue(BootConfigReader.parseBoolean(lines, "enable_experimental_dim_threading", true));
        assertFalse(BootConfigReader.parseBoolean(lines, "other_flag", true));
    }
}
