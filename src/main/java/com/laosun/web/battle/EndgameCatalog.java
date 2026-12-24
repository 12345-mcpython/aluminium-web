package com.laosun.web.battle;

import com.laosun.aluminium.data.EndgameModes;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns the engine's endgame catalog into the plain shape the stage picker reads.
 */
public final class EndgameCatalog {

    private EndgameCatalog() {
    }

    /**
     * The four modes, their seasons, entries, nodes and Starward variants.
     *
     * @return the catalog view
     */
    public static Views.EndgameView view() {
        List<Views.EndgameModeView> modes = new ArrayList<>();
        for (EndgameModes.Mode mode : EndgameModes.modes()) {
            List<Views.EndgameSeasonView> seasons = new ArrayList<>();
            for (EndgameModes.Season season : mode.seasons()) {
                List<Views.EndgameEntryView> entries = new ArrayList<>();
                for (EndgameModes.Entry entry : season.entries()) {
                    Views.StarwardView starward = entry.starward() == null ? null
                            : new Views.StarwardView(entry.starward().name(), entry.starward().nodes(),
                                    entry.starward().rounds(), effects(entry.starward().effects()));
                    entries.add(new Views.EndgameEntryView(entry.id(), entry.name(), entry.nodes(), starward,
                            entry.rounds(), effects(entry.effects())));
                }
                seasons.add(new Views.EndgameSeasonView(season.id(), entries));
            }
            modes.add(new Views.EndgameModeView(mode.id(), mode.name(), mode.english(), mode.starward(), seasons));
        }
        return new Views.EndgameView(modes);
    }

    private static List<Views.EffectView> effects(List<String> keys) {
        List<Views.EffectView> out = new ArrayList<>();
        for (EndgameModes.EffectText effect : EndgameModes.effects(keys)) {
            out.add(new Views.EffectView(effect.key(), effect.name(), effect.desc(), effect.modelled()));
        }
        return out;
    }
}
