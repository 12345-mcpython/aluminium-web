package com.laosun.web.battle;

import com.laosun.aluminium.content.GameData;
import com.laosun.aluminium.enums.SkillType;
import com.laosun.web.battle.Views.SkillBookView;
import com.laosun.web.battle.Views.SkillRowView;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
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
        SkillBookView book = SkillBook.of(1015, Map.of(SkillType.COMMON, 4, SkillType.SKILL, 6));

        SkillRowView common = book.skills().stream()
                .filter(row -> "COMMON".equals(row.slot())).findFirst().orElseThrow();
        Assertions.assertEquals(4, common.level());
        Assertions.assertTrue(common.equipped());

        SkillRowView extra = book.skills().stream()
                .filter(row -> row.dataSlot() == 9).findFirst().orElseThrow();
        Assertions.assertEquals("End", extra.name());
        Assertions.assertEquals("SKILL", extra.slot(), "the enhanced skill row edits the Skill slot's level");
        Assertions.assertEquals(6, extra.level(), book.skills().stream()
                .map(row -> row.dataSlot() + ":" + row.slot() + ":" + row.level() + ":" + row.equipped()).toList().toString());
        Assertions.assertTrue(extra.equipped(), "it shares the carried Skill slot rather than a new slot");
        Assertions.assertEquals("", extra.slotLabel());
    }

    @Test
    public void enhancedFormsShareTheLevelOfTheSkillTheyEnhance() {
        SkillBookView rappa = SkillBook.of(1317, Map.of(
                SkillType.COMMON, 6, SkillType.SKILL, 8, SkillType.ULTRA, 9));
        SkillRowView enhancedBasic = rappa.skills().stream()
                .filter(row -> row.dataSlot() == 8).findFirst().orElseThrow();
        Assertions.assertEquals("COMMON", enhancedBasic.slot());
        Assertions.assertEquals("强化普攻", enhancedBasic.slotLabel());
        Assertions.assertEquals(6, enhancedBasic.level());
        Assertions.assertTrue(enhancedBasic.equipped());
        SkillRowView enhancedBasicVariant = rappa.skills().stream()
                .filter(row -> row.dataSlot() == 10).findFirst().orElseThrow();
        Assertions.assertEquals("COMMON", enhancedBasicVariant.slot());
        Assertions.assertEquals(6, enhancedBasicVariant.level());
        for (int slot : List.of(14, 15, 16, 17)) {
            SkillRowView enhancedUltimate = rappa.skills().stream()
                    .filter(row -> row.dataSlot() == slot).findFirst().orElseThrow();
            Assertions.assertEquals("ULTRA", enhancedUltimate.slot());
            Assertions.assertEquals(9, enhancedUltimate.level());
        }

        SkillBookView blade = SkillBook.of(1205, Map.of(
                SkillType.COMMON, 5, SkillType.SKILL, 8, SkillType.ULTRA, 8, SkillType.TALENT, 8));
        SkillRowView forestOfSwords = blade.skills().stream()
                .filter(row -> row.dataSlot() == 8).findFirst().orElseThrow();
        Assertions.assertEquals("Forest of Swords", forestOfSwords.name());
        Assertions.assertEquals("COMMON", forestOfSwords.slot());
        Assertions.assertEquals("强化普攻", forestOfSwords.slotLabel());
        Assertions.assertEquals(5, forestOfSwords.level());
        Assertions.assertTrue(forestOfSwords.equipped());
    }
}
