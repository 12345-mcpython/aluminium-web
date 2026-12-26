package com.laosun.web.battle;

import com.laosun.aluminium.enums.AttributeType;
import com.laosun.aluminium.enums.RelicType;
import com.laosun.web.battle.Views.RelicFilterRequest;
import com.laosun.web.battle.Views.RelicLibraryItemView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Evaluates the relic library's combined filters. Values inside one criterion are alternatives (OR); every
 * non-empty criterion narrows the result together (AND). A null or empty criterion means no restriction.
 */
final class RelicFilter {

    private RelicFilter() {
    }

    static List<RelicLibraryItemView> apply(List<RelicLibraryItemView> library, RelicFilterRequest filter) {
        if (filter == null) {
            return List.copyOf(library);
        }
        Set<Integer> setIds = null;
        if (filter.setIds() != null && !filter.setIds().isEmpty()) {
            setIds = new HashSet<>();
            for (Integer setId : filter.setIds()) {
                if (setId == null) {
                    throw new IllegalArgumentException("a relic filter set id cannot be null");
                }
                setIds.add(setId);
            }
        }
        Set<String> slots = null;
        if (filter.slots() != null && !filter.slots().isEmpty()) {
            slots = new HashSet<>();
            for (String slot : filter.slots()) {
                try {
                    slots.add(RelicType.valueOf(slot).name());
                } catch (RuntimeException invalid) {
                    throw new IllegalArgumentException("unknown relic slot in filter: " + slot);
                }
            }
        }
        Set<String> mains = null;
        if (filter.mainStats() != null && !filter.mainStats().isEmpty()) {
            mains = new HashSet<>();
            for (String main : filter.mainStats()) {
                try {
                    mains.add(AttributeType.valueOf(main).name());
                } catch (RuntimeException invalid) {
                    throw new IllegalArgumentException("unknown relic main stat in filter: " + main);
                }
            }
        }
        Set<Integer> subCounts = null;
        if (filter.subCounts() != null && !filter.subCounts().isEmpty()) {
            subCounts = new HashSet<>();
            for (Integer count : filter.subCounts()) {
                if (count == null || count < 0 || count > 4) {
                    throw new IllegalArgumentException("a relic has 0-4 sub attributes, not " + count);
                }
                subCounts.add(count);
            }
        }
        String worn = filter.worn() == null ? "" : filter.worn().trim().toLowerCase(Locale.ROOT);
        if (!worn.isEmpty() && !worn.equals("all") && !worn.equals("worn") && !worn.equals("free")) {
            throw new IllegalArgumentException("the relic filter worn value must be all, worn or free");
        }

        List<RelicLibraryItemView> matched = new ArrayList<>();
        for (RelicLibraryItemView item : library) {
            if (setIds != null && !setIds.contains(item.setId())) {
                continue;
            }
            if (slots != null && !slots.contains(item.slot())) {
                continue;
            }
            if (mains != null && !mains.contains(item.main())) {
                continue;
            }
            if (subCounts != null && !subCounts.contains(item.subs() == null ? 0 : item.subs().size())) {
                continue;
            }
            if (worn.equals("worn") && item.equippedBy() == null) {
                continue;
            }
            if (worn.equals("free") && item.equippedBy() != null) {
                continue;
            }
            matched.add(item);
        }
        return List.copyOf(matched);
    }
}
