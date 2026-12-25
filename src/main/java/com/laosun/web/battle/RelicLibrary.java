package com.laosun.web.battle;

import com.laosun.core.BattleSession;
import com.laosun.web.battle.Views.RelicLibraryItemView;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.SubRequest;
import com.laosun.web.battle.Views.SubView;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Conversions between the saved relic-library item, the wire request and the core relic shape.
 *
 * <p>The library owns the item's identity and equipped-by fact. The engine-facing relic fields stay exactly the
 * same names, units and validation as an ordinary loadout's relic.
 */
final class RelicLibrary {

    private RelicLibrary() {
    }

    /** Builds the snapshot shape from a request, normalising a missing sub-attribute list to empty. */
    static RelicLibraryItemView view(int id, RelicRequest relic, Integer equippedBy) {
        List<SubView> subs = new ArrayList<>();
        if (relic.subs() != null) {
            for (SubRequest sub : relic.subs()) {
                subs.add(new SubView(sub.type(), sub.promoteLevel(), sub.attributeLevel()));
            }
        }
        return new RelicLibraryItemView(id, relic.setId(), relic.slot(), relic.star(), relic.level(),
                relic.main(), List.copyOf(subs), equippedBy);
    }

    /** Turns a persisted item back into the same request shape a loadout uses. */
    static RelicRequest request(RelicLibraryItemView item) {
        List<SubRequest> subs = new ArrayList<>();
        if (item.subs() != null) {
            for (SubView sub : item.subs()) {
                subs.add(new SubRequest(sub.type(), sub.promoteLevel(), sub.attributeLevel()));
            }
        }
        return new RelicRequest(item.setId(), item.slot(), item.star(), item.level(), item.main(),
                List.copyOf(subs));
    }

    /** Normalises null nested fields read from a hand-edited file. */
    static RelicLibraryItemView normalized(RelicLibraryItemView item) {
        if (item == null) {
            return null;
        }
        return new RelicLibraryItemView(item.id(), item.setId(), item.slot(), item.star(), item.level(),
                item.main(), item.subs() == null ? List.of() : List.copyOf(item.subs()), item.equippedBy());
    }

    static RelicLibraryItemView withEquipped(RelicLibraryItemView item, Integer cid) {
        return new RelicLibraryItemView(item.id(), item.setId(), item.slot(), item.star(), item.level(),
                item.main(), item.subs(), cid);
    }

    /** Whether a built loadout relic is exactly the piece this library item describes. */
    static boolean matches(RelicLibraryItemView item, BattleSession.RelicSpec spec) {
        if (item == null || spec == null) {
            return false;
        }
        if (item.setId() != spec.setId() || !Objects.equals(item.slot(), spec.slot())
                || item.star() != spec.star() || item.level() != spec.level()
                || !Objects.equals(item.main(), spec.main())) {
            return false;
        }
        List<SubView> subs = item.subs() == null ? List.of() : item.subs();
        if (subs.size() != spec.subs().size()) {
            return false;
        }
        for (int i = 0; i < subs.size(); i++) {
            SubView left = subs.get(i);
            BattleSession.SubSpec right = spec.subs().get(i);
            if (!Objects.equals(left.type(), right.type()) || left.promoteLevel() != right.promoteLevel()
                    || left.attributeLevel() != right.attributeLevel()) {
                return false;
            }
        }
        return true;
    }
}
