package com.laosun.web.battle;

import com.laosun.aluminium.content.GameData;
import com.laosun.aluminium.enums.SkillType;
import com.laosun.web.battle.Views.SkillBookView;
import com.laosun.web.battle.Views.SkillRowView;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Map;

/** Data-only skill rows without a player slot must not break the readable kit of the whole roster. */
public class SkillBookTest {

    @Test
    public void everyRosterCharacterHasAReadableKitIncludingRowsWithNoPlayerSlot() {
        int unmappedRows = 0;
        for (int cid : GameData.DEFAULT.characters().keySet()) {
            SkillBookView book = SkillBook.of(cid);
            Assertions.assertEquals(cid, book.cid());
            Assertions.assertFalse(book.skills().isEmpty(), "cid " + cid + " has no readable rows");
            for (SkillRowView row : book.skills()) {
                if (row.slot() == null) {
                    unmappedRows++;
                    Assertions.assertEquals("", row.slotLabel(), "an unmapped row has no invented player slot name");
                    Assertions.assertFalse(row.equipped(), "an unmapped row was not installed on the character");
                    Assertions.assertTrue(row.dataSlot() > 0);
                    Assertions.assertEquals(1, row.level(), "an unmapped row falls back to its first data row");
                }
            }
        }
        Assertions.assertTrue(unmappedRows > 0, "the roster contains data-only rows this regression guards");
    }

    @Test
    public void anUnmappedRowIsReadableBesideARequestedLevelForARealSkill() {
        SkillBookView book = SkillBook.of(1015, Map.of(SkillType.COMMON, 4));

        SkillRowView common = book.skills().stream()
                .filter(row -> "COMMON".equals(row.slot())).findFirst().orElseThrow();
        Assertions.assertEquals(4, common.level());
        Assertions.assertTrue(common.equipped());

        SkillRowView extra = book.skills().stream()
                .filter(row -> row.slot() == null && row.dataSlot() == 9).findFirst().orElseThrow();
        Assertions.assertEquals("End", extra.name());
        Assertions.assertEquals(1, extra.level());
        Assertions.assertFalse(extra.equipped());
        Assertions.assertEquals("", extra.slotLabel());
    }
}
