package com.laosun.web.battle;

import com.laosun.aluminium.content.GameData;
import com.laosun.aluminium.model.CharacterData;
import com.laosun.aluminium.model.Translate;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The Chinese names the engine's own data already carries, by character id.
 *
 * <p>The camps draw a character by its ENGLISH name ({@code Character.getName()} reads the same field), so a
 * screen that wants the Chinese one has to ask the data rather than the unit. Nothing is translated here: a
 * character whose data states no Chinese name simply has none, and is left to the name it does have.
 */
final class Names {

    private static final Map<Integer, String> CHARACTERS = read();

    private Names() {
    }

    /**
     * One character's Chinese name, as its data states it.
     *
     * @param cid the character id
     * @return the name, or an empty string when the data states none
     */
    static String of(int cid) {
        return CHARACTERS.getOrDefault(cid, "");
    }

    private static Map<Integer, String> read() {
        Map<Integer, String> names = new LinkedHashMap<>();
        for (Map.Entry<Integer, CharacterData> entry : GameData.DEFAULT.characters().entrySet()) {
            Translate name = entry.getValue().name();
            String chinese = name == null ? null : name.chinese();
            if (chinese != null && !chinese.isBlank()) {
                names.put(entry.getKey(), chinese);
            }
        }
        return Map.copyOf(names);
    }
}
