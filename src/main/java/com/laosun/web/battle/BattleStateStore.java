package com.laosun.web.battle;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;

/**
 * The small JSON file behind {@link PersistedBattleState}.
 *
 * <p>Writes go to a temporary file in the same directory and are then moved over the real one, so a stopped server
 * leaves either the previous complete file or the next complete file, never half a write. A missing, unreadable or
 * outdated file is not fatal: the runtime falls back to its own demo settings and the next change replaces it.
 */
@Component
public class BattleStateStore {

    private static final Logger log = LoggerFactory.getLogger(BattleStateStore.class);

    private final Path file;
    private final JsonMapper json = JsonMapper.builder().build();

    @Autowired
    public BattleStateStore(@Value("${aluminium.state-file:}") String configured) {
        this(configured == null || configured.isBlank() ? defaultFile() : Path.of(configured));
    }

    BattleStateStore(Path file) {
        this.file = file.toAbsolutePath();
    }

    private static Path defaultFile() {
        return Path.of(System.getProperty("user.home"), ".aluminium", "web-state.json");
    }

    /** Reads the saved settings, or empty when there are none yet or the file cannot be read. */
    Optional<PersistedBattleState> read() {
        if (!Files.isRegularFile(file)) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(json.readValue(file.toFile(), PersistedBattleState.class));
        } catch (Exception unreadable) {
            log.warn("Could not read saved battle settings from {}; using the demo settings", file, unreadable);
            return Optional.empty();
        }
    }

    /** Writes a complete saved state; a failed write is logged and leaves the in-memory configuration running. */
    void write(PersistedBattleState state) {
        Path directory = file.getParent();
        Path temporary = null;
        try {
            Files.createDirectories(directory);
            temporary = Files.createTempFile(directory, file.getFileName().toString() + ".", ".tmp");
            json.writerWithDefaultPrettyPrinter().writeValue(temporary.toFile(), state);
            try {
                Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException notAtomic) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
            temporary = null;
        } catch (Exception failed) {
            log.warn("Could not save battle settings to {}", file, failed);
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException ignored) {
                    // Already logging the original failure; a stray temporary file is harmless.
                }
            }
        }
    }
}
