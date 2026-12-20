package com.laosun.web.battle;

import com.laosun.aluminium.entity.CanHit;
import com.laosun.aluminium.entity.Character;
import com.laosun.aluminium.entity.Enemy;
import com.laosun.aluminium.data.SkillData;
import com.laosun.aluminium.enums.AttributeType;
import com.laosun.aluminium.enums.DamageElement;
import com.laosun.aluminium.enums.SkillType;
import com.laosun.aluminium.model.DoubleValue;
import com.laosun.aluminium.skill.Skill;
import com.laosun.core.BattleSession;
import com.laosun.core.PartyPicker;
import com.laosun.web.battle.Views.AxisView;
import com.laosun.web.battle.Views.LoadoutRequest;
import com.laosun.web.battle.Views.LoadoutView;
import com.laosun.web.battle.Views.LogView;
import com.laosun.web.battle.Views.PreviewView;
import com.laosun.web.battle.Views.SkillBookView;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.RelicView;
import com.laosun.web.battle.Views.SubRequest;
import com.laosun.web.battle.Views.SubView;
import com.laosun.web.battle.Views.WeaponRequest;
import com.laosun.web.battle.Views.SkillView;
import com.laosun.web.battle.Views.Snapshot;
import com.laosun.web.battle.Views.TargetView;
import com.laosun.web.battle.Views.TechniqueView;
import com.laosun.web.battle.Views.UnitView;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The one battle this server plays, and the one thread that touches it.
 *
 * <p>Every read and every mutation runs on {@link #actor}, so the engine is never entered from two threads at once
 * and a snapshot can never be assembled halfway through a turn. HTTP threads only post an intent and wait.
 */
@Component
public class BattleRuntime implements DisposableBean {

    private final ExecutorService actor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "battle");
        thread.setDaemon(true);
        return thread;
    });

    private final EventStream events;

    /** Built on the actor thread on first use, so the engine is only ever touched from there. */
    private BattleSession session;

    public BattleRuntime(EventStream events) {
        this.events = events;
    }

    /**
     * Stops the battle thread. The thread is a daemon, so a plain JVM exit would not wait for it, but a context
     * restart inside one JVM would otherwise leave the old thread -- and the battle it holds -- running for good.
     */
    @Override
    public void destroy() {
        actor.shutdownNow();
    }

    // ------------------------------------------------------------------ reads

    /**
     * The screen as it stands.
     *
     * @return a snapshot
     */
    public Snapshot state() {
        return run(this::snapshot);
    }

    /**
     * Opens a stream and sends the current screen down it.
     *
     * @return the emitter
     */
    public SseEmitter stream() {
        SseEmitter emitter = events.open();
        try {
            emitter.send(SseEmitter.event().name("state").data(state()));
        } catch (Exception closed) {
            emitter.completeWithError(closed);
        }
        return emitter;
    }

    // --------------------------------------------------------------- commands

    /**
     * Records what the acting character will do.
     *
     * @param slot   the skill slot, as the engine names it
     * @param target the id of what to aim it at
     * @return the screen afterwards
     */
    public Snapshot order(String slot, String target) {
        return publish(run(() -> {
            BattleSession s = session();
            BattleSession.SkillOption option = s.availableSkills().stream()
                    .filter(candidate -> candidate.label().equals(slot))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("no such skill: " + slot));
            if (!option.usable()) {
                throw new IllegalArgumentException(option.unavailableWhy());
            }
            CanHit unit = addressable().get(target);
            if (unit == null || !s.targetsFor(option.skill()).contains(unit)) {
                throw new IllegalArgumentException("not a legal target: " + target);
            }
            s.order(option.skill(), List.of(unit));
            return snapshot();
        }));
    }

    /**
     * Drops the choice made for the coming turn.
     *
     * @return the screen afterwards
     */
    public Snapshot forget() {
        return publish(run(() -> {
            session().forgetOrders();
            return snapshot();
        }));
    }

    /**
     * Takes one turn.
     *
     * <p>Our own turn has to be ORDERED first: without a decision the engine's policy would pick the skill and the
     * target on the player's behalf, which reads as "I pressed advance and my character attacked" -- a turn taken
     * without a choice. An inserted ultimate is not a turn and does not count as one.
     *
     * @param auto whether the caller is the auto-play loop, which exists to let the engine play our side
     * @return the screen afterwards
     */
    public Snapshot advance(boolean auto) {
        return publish(run(() -> {
            BattleSession s = session();
            if (!auto && s.awaitingOrders() && !s.hasOrders()) {
                throw new IllegalArgumentException("our turn needs an order before it can be taken");
            }
            s.advance();
            return snapshot();
        }));
    }

    /**
     * Inserts one party member's ultimate.
     *
     * @param member the position in the party
     * @return the screen afterwards
     */
    public Snapshot ultra(int member) {
        return publish(run(() -> {
            session().insertUltra(member);
            return snapshot();
        }));
    }

    /**
     * Switches one character's technique on or off, for the NEXT battle.
     *
     * @param cid the character id
     * @return the screen afterwards
     */
    public Snapshot technique(int cid) {
        return publish(run(() -> {
            session().toggleTechnique(cid);
            return snapshot();
        }));
    }

    /**
     * Steps the log filter.
     *
     * @return the screen afterwards
     */
    public Snapshot filter() {
        return publish(run(() -> {
            session().cycleLogFilter();
            return snapshot();
        }));
    }

    /**
     * Starts a new battle.
     *
     * @param ids the party, or empty for the demo party the session was built with
     * @return the screen afterwards
     */
    public Snapshot reset(List<Integer> ids, List<Integer> techniques, List<LoadoutRequest> loadouts) {
        return publish(run(() -> {
            BattleSession s = session();
            java.util.Set<Integer> declared = techniques == null ? null : new LinkedHashSet<>(techniques);
            try {
                if (loadouts != null && !loadouts.isEmpty()) {
                    if (loadouts.size() > PartyPicker.MAX_MEMBERS) {
                        throw new IllegalArgumentException("a party takes at most " + PartyPicker.MAX_MEMBERS + " members");
                    }
                    s.resetWithLoadouts(Loadouts.of(loadouts), declared, Loadouts.levelsOf(loadouts));
                } else if (ids == null || ids.isEmpty()) {
                    s.reset();
                } else {
                    if (ids.size() > PartyPicker.MAX_MEMBERS) {
                        throw new IllegalArgumentException("a party takes at most " + PartyPicker.MAX_MEMBERS + " members");
                    }
                    s.resetWith(new PartyPicker(ids).slots(), declared);
                }
            } catch (IllegalArgumentException refused) {
                throw refused;
            } catch (RuntimeException broken) {
                // A party the engine cannot start is a refusal, not a server fault: the caller chose it, and the
                // engine's own words say why. The fight on screen is untouched -- the session only commits a
                // battle once it has started.
                throw new IllegalArgumentException("this party cannot start a battle: " + broken.getMessage(), broken);
            }
            return snapshot();
        }));
    }

    /**
     * One character's whole kit, read from the engine's own skill table.
     *
     * @param cid the character
     * @return the kit
     */
    public SkillBookView skills(int cid, Map<String, Integer> levels) {
        return run(() -> {
            try {
                return SkillBook.of(cid, Loadouts.levelsOf(levels));
            } catch (IllegalArgumentException refused) {
                throw refused;
            } catch (RuntimeException broken) {
                throw new IllegalArgumentException("this character has no readable kit: " + broken.getMessage(),
                        broken);
            }
        });
    }

    /**
     * What a loadout comes to, without touching the fight on screen.
     *
     * <p>Built on the battle thread like every other engine call, and it never reads or writes the session: a
     * preview is a question about equipment, not a move in the battle.
     *
     * @param request who it is and what it wears
     * @return the preview
     */
    public PreviewView preview(LoadoutRequest request) {
        return run(() -> {
            try {
                return EquipmentPreview.of(request);
            } catch (IllegalArgumentException refused) {
                throw refused;
            } catch (RuntimeException broken) {
                throw new IllegalArgumentException("this equipment cannot be built: " + broken.getMessage(), broken);
            }
        });
    }

    /**
     * Applies a setting for the NEXT battle.
     *
     * <p>The settings are applied when a battle is built, exactly like the technique switches, so this does not reach
     * into the fight on screen; the next start is what uses them.
     *
     * @param enemyLevel the enemy level, or null to leave it alone
     * @return the screen afterwards
     */
    public Snapshot settings(Integer enemyLevel) {
        return publish(run(() -> {
            BattleSession s = session();
            if (enemyLevel != null) {
                s.enemyLevel(enemyLevel);
            }
            return snapshot();
        }));
    }

    // ----------------------------------------------------------------- plumbing

    private <T> T run(Callable<T> work) {
        try {
            return actor.submit(work).get(60, TimeUnit.SECONDS);
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException(cause);
        } catch (TimeoutException slow) {
            throw new IllegalStateException("the battle did not answer in time", slow);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    private Snapshot publish(Snapshot snapshot) {
        events.publish(snapshot);
        return snapshot;
    }

    private BattleSession session() {
        if (session == null) {
            session = new BattleSession();
        }
        return session;
    }

    /** Every unit a command may name, by the id the wire uses. */
    private Map<String, CanHit> addressable() {
        BattleSession s = session();
        Map<String, CanHit> byId = new LinkedHashMap<>();
        List<Character> party = s.party();
        for (int i = 0; i < party.size(); i++) {
            byId.put("party:" + i, party.get(i));
        }
        List<Enemy> foes = s.enemies();
        for (int i = 0; i < foes.size(); i++) {
            byId.put("enemy:" + i, foes.get(i));
        }
        return byId;
    }

    private Snapshot snapshot() {
        BattleSession s = session();
        Map<CanHit, String> ids = new IdentityHashMap<>();
        List<Character> party = s.party();
        List<Enemy> foes = s.enemies();

        List<UnitView> ours = new ArrayList<>();
        for (int i = 0; i < party.size(); i++) {
            ids.put(party.get(i), "party:" + i);
            ours.add(unit(s, "party", i, party.get(i)));
        }
        List<UnitView> theirs = new ArrayList<>();
        for (int i = 0; i < foes.size(); i++) {
            ids.put(foes.get(i), "enemy:" + i);
            theirs.add(unit(s, "enemy", i, foes.get(i)));
        }

        List<AxisView> axis = new ArrayList<>();
        for (BattleSession.ActionSlot place : s.actionAxis()) {
            axis.add(new AxisView(place.name(), place.ours(), place.actionValue(),
                    s.gaugeProgress(place.signal())));
        }

        List<SkillView> skills = new ArrayList<>();
        if (s.awaitingOrders()) {
            for (BattleSession.SkillOption option : s.availableSkills()) {
                List<TargetView> targets = new ArrayList<>();
                for (CanHit candidate : s.targetsFor(option.skill())) {
                    String id = ids.get(candidate);
                    if (id != null) {
                        targets.add(new TargetView(id, candidate.getName()));
                    }
                }
                skills.add(new SkillView(option.label(), option.usable(), option.unavailableWhy(), targets,
                        skillElement(option.skill())));
            }
        }

        List<LogView> log = new ArrayList<>();
        for (BattleSession.TurnLog entry : s.log()) {
            if (s.logFilter().shows(entry)) {
                log.add(new LogView(entry.turn(), entry.actor(), entry.side(), entry.action()));
            }
        }

        // The opening effects, which the log only writes once the first turn starts. They are already in force on the
        // units, so a screen that showed nothing here would say the states appeared from nowhere.
        List<LogView> opening = new ArrayList<>();
        for (BattleSession.TurnLog entry : s.pendingOpening()) {
            if (s.logFilter().shows(entry)) {
                opening.add(new LogView(entry.turn(), entry.actor(), entry.side(), entry.action()));
            }
        }

        Map<Integer, String> names = new LinkedHashMap<>();
        for (PartyPicker.Choice choice : PartyPicker.roster()) {
            names.put(choice.id(), choice.name());
        }
        List<TechniqueView> techniques = new ArrayList<>();
        for (BattleSession.Slot slot : s.partySlots()) {
            techniques.add(new TechniqueView(slot.cid(), names.getOrDefault(slot.cid(), "#" + slot.cid()),
                    s.techniqueOn(slot.cid())));
        }

        return new Snapshot(
                s.status().name(), s.isOver(), s.hasStarted(),
                s.awaitingOrders(), s.hasOrders(),
                s.round(), s.turnsTaken(), s.skillPoints(), s.maxSkillPoints(),
                s.nextActorName(), s.lastActor(), s.lastAction(), s.notice(),
                ours, theirs, axis, skills, s.membersWithAReadyUltimate(),
                log, opening, s.trimmedLogEntries(), s.logFilter().label(),
                s.partyIds(), PartyPicker.MAX_MEMBERS,
                techniques, s.enemyLevel(), BattleSession.enemyLevels(), loadoutsOf(s));
    }

    /** What the party wears, for the equipment screen. */
    private static List<LoadoutView> loadoutsOf(BattleSession s) {
        List<LoadoutView> out = new ArrayList<>();
        for (BattleSession.Loadout member : s.partyLoadouts()) {
            BattleSession.WeaponSpec weapon = member.weapon();
            List<RelicView> relics = new ArrayList<>();
            for (BattleSession.RelicSpec relic : member.relics()) {
                List<SubView> subs = new ArrayList<>();
                for (BattleSession.SubSpec sub : relic.subs()) {
                    subs.add(new SubView(sub.type(), sub.promoteLevel(), sub.attributeLevel()));
                }
                relics.add(new RelicView(relic.setId(), relic.slot(), relic.star(), relic.level(), relic.main(), subs));
            }
            Map<SkillType, Integer> levels = s.partySkillLevels().get(member.cid());
            Map<String, Integer> wireLevels = new LinkedHashMap<>();
            if (levels != null) {
                levels.forEach((slot, level) -> wireLevels.put(slot.name(), level));
            }
            out.add(new LoadoutView(member.cid(), member.level(),
                    weapon == null ? null : weapon.wid(),
                    weapon == null ? null : weapon.level(),
                    weapon != null && weapon.promoted(),
                    weapon == null ? null : weapon.rank(),
                    relics, wireLevels));
        }
        return out;
    }

    private static UnitView unit(BattleSession s, String camp, int index, CanHit who) {
        // The toughness bar is an enemy's own: a character or a summon has none, and the engine says so by type.
        double toughness = 0;
        double maxToughness = 0;
        int toughnessBars = 0;
        boolean broken = false;
        String toughnessElement = "";
        List<String> weaknesses = List.of();
        if (who instanceof Enemy foe) {
            toughness = foe.getStance();
            maxToughness = foe.getMaxStance();
            toughnessBars = foe.getStanceCount();
            broken = foe.isBroken();
            toughnessElement = name(foe.getStanceType());
            weaknesses = weaknessesOf(foe);
        }
        String element = who instanceof Character hero ? name(hero.getElement()) : "";
        return new UnitView(camp, index, who.getName(), who.isDeath(),
                who.getCurrentHp(), who.getMaxHp(), who.getShield(),
                who.getCurrentEnergy(), who.getMaxEnergy(),
                attribute(who, AttributeType.SPEED),
                attribute(who, AttributeType.ATTACK),
                attribute(who, AttributeType.DEFENCE),
                s.brokenTurnsLeft(who), s.ultimateReady(who), PlainText.states(who),
                toughness, maxToughness, toughnessBars, broken,
                element, toughnessElement, weaknesses, PlainText.stats(who));
    }

    /** An element as the data spells it, or empty for "this unit has none" - which is a fact, not a failure. */
    private static String name(DamageElement element) {
        return element == null ? "" : element.getElementName();
    }

    /**
     * Everything an enemy is weak to, in the engine's own element order: the weaknesses its data gave it plus the
     * ones an effect inserted. A restricted weakness is every element at once, which is what the engine judges by.
     *
     * @param foe the enemy
     * @return the element names, never null
     */
    private static List<String> weaknessesOf(Enemy foe) {
        List<String> names = new ArrayList<>();
        for (DamageElement element : DamageElement.values()) {
            if (foe.isWeakTo(element)) {
                names.add(element.getElementName());
            }
        }
        return List.copyOf(names);
    }

    /**
     * A skill's damage element, or empty when it has none (a heal or a buff) or is the placeholder the loader hands
     * back for a row the data does not have - that placeholder claims PHYSICAL and would lie.
     *
     * @param skill the skill
     * @return the element name, or empty
     */
    private static String skillElement(Skill skill) {
        SkillData data = skill == null ? null : skill.getData();
        if (data == null || !data.isLoaded()) {
            return "";
        }
        return name(data.getElement());
    }

    private static double attribute(CanHit unit, AttributeType type) {
        DoubleValue held = unit.getAttribute(type);
        return held == null ? 0 : held.get();
    }
}
