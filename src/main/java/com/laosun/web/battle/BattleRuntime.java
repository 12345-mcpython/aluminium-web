package com.laosun.web.battle;

import com.laosun.aluminium.battle.EntryMethod;
import com.laosun.aluminium.data.ExRanks;
import com.laosun.aluminium.data.EndgameModes;
import com.laosun.aluminium.entity.CanHit;
import com.laosun.aluminium.entity.Character;
import com.laosun.aluminium.entity.Enemy;
import com.laosun.aluminium.entity.Summon;
import com.laosun.aluminium.data.SkillData;
import com.laosun.aluminium.enums.AttributeType;
import com.laosun.aluminium.enums.DamageElement;
import com.laosun.aluminium.enums.SkillType;
import com.laosun.aluminium.model.DoubleValue;
import com.laosun.aluminium.skill.Skill;
import com.laosun.core.BattleSession;
import com.laosun.core.PartyPicker;
import com.laosun.web.battle.Views.AxisView;
import com.laosun.web.battle.Views.ExRankChoiceView;
import com.laosun.web.battle.Views.LoadoutRequest;
import com.laosun.web.battle.Views.LoadoutView;
import com.laosun.web.battle.Views.LogView;
import com.laosun.web.battle.Views.PreviewView;
import com.laosun.web.battle.Views.RelicLibraryItemView;
import com.laosun.web.battle.Views.RelicPreview;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.SkillBookView;
import com.laosun.web.battle.Views.SkillView;
import com.laosun.web.battle.Views.Snapshot;
import com.laosun.web.battle.Views.TargetView;
import com.laosun.web.battle.Views.TechniqueView;
import com.laosun.web.battle.Views.UnitView;
import com.laosun.web.battle.Views.WeaponRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * The one battle this server plays, and the one thread that touches it.
 *
 * <p>A battle has a life of its own: it is OPENED, STARTED, and then destroyed -- by closing it, or by its own
 * ending. Nothing is built until it is started, so an opened battle shows a party and its settings rather than a
 * fight, and a destroyed one leaves the party, the equipment, the skill levels and the settings standing for the
 * next one.
 *
 * <p>Every read and every mutation runs on {@link #actor}, so the engine is never entered from two threads at once
 * and a snapshot can never be assembled halfway through a turn. HTTP threads only post an intent and wait.
 */
@Component
public class BattleRuntime implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(BattleRuntime.class);

    /** Where the fight stands. */
    public enum Phase {
        /** No battle is open. */
        IDLE,
        /** A battle is open but not started, so the engine has built nothing yet. */
        ARMED,
        /** A battle is running. */
        RUNNING,
        /** A battle has ended and is about to be destroyed. */
        OVER
    }

    /** How long a finished battle stays on screen before it is destroyed. */
    private static final long OVER_LINGER_SECONDS = 3;

    private final ScheduledExecutorService actor = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "battle");
        thread.setDaemon(true);
        return thread;
    });

    private final EventStream events;

    /** The file that keeps the settings for the next run, or null when this runtime is used without persistence. */
    private final BattleStateStore states;

    /** The battle on screen, or null while none is started. Built and dropped on the actor thread only. */
    private BattleSession session;

    /** Whether a battle is open at all -- true from open to close, started or not. */
    private boolean opened;

    /** Bumped whenever a battle is built or destroyed, so a scheduled destroy only ever drops its own battle. */
    private long generation;

    /** Whether the settings below have been read from the engine's own demo yet. */
    private boolean configured;

    /** The party the next battle is built with, in slot order; survives a destroyed battle. */
    private List<BattleSession.Loadout> loadouts = List.of();

    /** The skill levels the next battle is built at, by cid and slot. */
    private Map<Integer, Map<SkillType, Integer>> skillLevels = Map.of();

    /** The ids whose technique is declared for the next battle. */
    private final Set<Integer> techniquesOn = new LinkedHashSet<>();

    /** The party member who actually enters the next battle. */
    private Integer entrant;

    /** How that entrant opens the fight: TECHNIQUE or MAP_ATTACK. */
    private EntryMethod entryMethod = EntryMethod.TECHNIQUE;

    /** The level the next battle's enemies are built at. */
    private int enemyLevel;

    /** The endgame stage the next battle is built from, or {@code null} for the demo battle. */
    private Integer stageId;

    /** Whether relics may break the game's own limits; off by default, and a setting rather than a request flag. */
    private boolean unboundedRelics;

    /** Saved relic pieces, in stable id order; the library itself survives restarts independently of loadouts. */
    private List<RelicLibraryItemView> relicLibrary = List.of();

    /** The next identity to hand out, persisted so a deleted id is never reused for a different piece. */
    private int nextRelicId = 1;

    public BattleRuntime(EventStream events) {
        this(events, null);
    }

    @Autowired
    public BattleRuntime(EventStream events, BattleStateStore states) {
        this.events = events;
        this.states = states;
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

    // --------------------------------------------------------------- lifecycle

    /**
     * Opens a battle. Nothing is built yet: the screen shows the party and the settings it would start with.
     *
     * @return the screen afterwards
     */
    public Snapshot open() {
        return publish(run(() -> {
            ensureConfigured();
            opened = true;
            return snapshot();
        }));
    }

    /**
     * Starts the open battle, which is where the engine builds it.
     *
     * <p>A party the engine cannot start is a refusal and leaves the battle open and unstarted, so the party can
     * be changed and started again.
     *
     * @return the screen afterwards
     */
    public Snapshot start() {
        return publish(run(() -> {
            ensureConfigured();
            if (session != null) {
                throw new IllegalArgumentException("a battle is already running; close it first");
            }
            if (!opened) {
                throw new IllegalArgumentException("no battle is open; open one before starting it");
            }
            if (loadouts.isEmpty()) {
                throw new IllegalArgumentException("a battle needs at least one party member");
            }
            BattleSession built = new BattleSession();
            try {
                built.unboundedRelics(unboundedRelics);
                built.enemyLevel(enemyLevel);
                built.stage(stageId);
                built.resetWithLoadouts(loadouts, new LinkedHashSet<>(techniquesOn), skillLevels,
                        entrant == null ? null : new BattleSession.Entry(entrant, entryMethod));
            } catch (IllegalArgumentException refused) {
                throw refused;
            } catch (RuntimeException broken) {
                // A party the engine cannot start is a refusal, not a server fault: the caller chose it, and the
                // engine's own words say why. Nothing was built, so there is nothing to put back.
                throw new IllegalArgumentException("this party cannot start a battle: " + broken.getMessage(), broken);
            }
            session = built;
            generation++;
            return snapshot();
        }));
    }

    /**
     * Destroys the battle on screen, started or not. The party, the equipment, the skill levels and the settings
     * stay as they are, ready for the next one.
     *
     * @return the screen afterwards
     */
    public Snapshot close() {
        return publish(run(() -> {
            ensureConfigured();
            session = null;
            opened = false;
            generation++;
            return snapshot();
        }));
    }

    /**
     * Chooses the endgame stage the NEXT battle is built from. {@code null} returns to the demo battle.
     *
     * <p>The choice is a setting like the enemy level: it never reaches into the battle on screen, and it
     * survives a destroyed battle. Only a stage named by the endgame catalog is accepted.
     *
     * @param stageId the stage id, or {@code null} for the demo battle
     * @return the screen afterwards
     */
    public Snapshot stage(Integer stageId) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            if (stageId != null && !EndgameModes.hasStage(stageId)) {
                throw new IllegalArgumentException("stage " + stageId + " is not an endgame stage");
            }
            this.stageId = stageId;
            remember();
            return snapshot();
        }));
    }

    // ---------------------------------------------------------------- settings

    /**
     * Names the party the next battle is built with. A member who was already in the party keeps what it wears
     * and the levels it was built at; a new one starts bare.
     *
     * @param ids        the party, in slot order
     * @param techniques the ids whose technique is declared, or null for every member
     * @return the screen afterwards
     */
    public Snapshot party(List<Integer> ids, List<Integer> techniques) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            if (ids == null || ids.isEmpty()) {
                throw new IllegalArgumentException("a battle needs at least one party member");
            }
            if (ids.size() > PartyPicker.MAX_MEMBERS) {
                throw new IllegalArgumentException("a party takes at most " + PartyPicker.MAX_MEMBERS + " members");
            }
            if (new LinkedHashSet<>(ids).size() != ids.size()) {
                throw new IllegalArgumentException("a party cannot hold the same character twice");
            }
            Map<Integer, BattleSession.Loadout> worn = new LinkedHashMap<>();
            for (BattleSession.Loadout member : loadouts) {
                worn.put(member.cid(), member);
            }
            Map<Integer, Map<SkillType, Integer>> levels = new LinkedHashMap<>();
            for (int cid : ids) {
                Map<SkillType, Integer> own = skillLevels.get(cid);
                if (own != null) {
                    levels.put(cid, own);
                }
            }
            List<BattleSession.Loadout> next = new ArrayList<>();
            for (int cid : ids) {
                BattleSession.Loadout kept = worn.get(cid);
                next.add(kept != null ? kept
                        : new BattleSession.Loadout(cid, BattleSession.pickedLevel(), null, List.of()));
            }
            loadouts = List.copyOf(next);
            skillLevels = Map.copyOf(levels);
            clearEquippedOutside(new LinkedHashSet<>(ids));
            techniquesOn.clear();
            for (int cid : ids) {
                if (techniques == null || techniques.contains(cid)) {
                    techniquesOn.add(cid);
                }
            }
            settleEntry();
            remember();
            return snapshot();
        }));
    }

    /**
     * Names the whole party's non-relic loadout fields for the next battle. Relics are not accepted here: the
     * pieces already equipped through the relic library stay on their members, and new members wear none.
     *
     * @param requests the party and what each member wears
     * @return the screen afterwards
     */
    public Snapshot loadouts(List<LoadoutRequest> requests) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            if (requests == null || requests.isEmpty()) {
                throw new IllegalArgumentException("a battle needs at least one party member");
            }
            if (requests.size() > PartyPicker.MAX_MEMBERS) {
                throw new IllegalArgumentException("a party takes at most " + PartyPicker.MAX_MEMBERS + " members");
            }
            Set<Integer> members = new LinkedHashSet<>();
            for (LoadoutRequest request : requests) {
                if (!members.add(request.cid())) {
                    throw new IllegalArgumentException("a party cannot hold the same character twice");
                }
            }
            List<BattleSession.Loadout> next = Loadouts.of(requests, relicsByCid(), unboundedRelics);
            clearEquippedOutside(members);
            loadouts = List.copyOf(next);
            skillLevels = Map.copyOf(Loadouts.levelsOf(requests));
            // The technique switches are a setting, not part of the equipment: a member who was already in the
            // party keeps theirs, and one who just joined starts with theirs declared.
            techniquesOn.retainAll(members);
            techniquesOn.addAll(members);
            settleEntry();
            remember();
            return snapshot();
        }));
    }

    // -------------------------------------------------------------- relic library

    /**
     * Reads the saved relic library in stable id order without changing the battle or its settings.
     *
     * @return the saved relics, each with the id and the party member wearing it (if any)
     */
    public List<RelicLibraryItemView> relics() {
        return run(() -> {
            ensureConfigured();
            return List.copyOf(relicLibrary);
        });
    }

    /**
     * Saves one concrete relic piece in the library. The piece is validated by the same engine-facing rules a
     * loadout uses before it receives its never-reused identity.
     *
     * @param request the piece's set, slot, star, level, main attribute and sub-attributes
     * @return the screen afterwards, including the updated library
     */
    public Snapshot addRelic(RelicRequest request) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            Loadouts.checkRelic(request, unboundedRelics);
            if (nextRelicId < 1 || nextRelicId == Integer.MAX_VALUE) {
                throw new IllegalArgumentException("the relic library cannot allocate another id");
            }
            int id = nextRelicId++;
            List<RelicLibraryItemView> next = new ArrayList<>(relicLibrary);
            next.add(RelicLibrary.view(id, request, null));
            relicLibrary = List.copyOf(next);
            remember();
            return snapshot();
        }));
    }

    /**
     * Updates one saved relic's stats. A relic's slot is part of its identity and cannot be changed; an equipped
     * relic's copy on its party member is updated with it, so the next battle uses the new stats.
     *
     * @param id      the saved relic
     * @param request the new piece stats
     * @return the screen afterwards
     */
    public Snapshot updateRelic(int id, RelicRequest request) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            int index = relicIndex(id);
            RelicLibraryItemView previous = relicLibrary.get(index);
            if (!Objects.equals(previous.slot(), request == null ? null : request.slot())) {
                throw new IllegalArgumentException("a relic's slot cannot be changed");
            }
            Loadouts.checkRelic(request, unboundedRelics);
            RelicLibraryItemView updated = RelicLibrary.view(id, request, previous.equippedBy());
            if (updated.equippedBy() != null) {
                replaceEquippedRelic(updated.equippedBy(), updated);
            }
            List<RelicLibraryItemView> next = new ArrayList<>(relicLibrary);
            next.set(index, updated);
            relicLibrary = List.copyOf(next);
            remember();
            return snapshot();
        }));
    }

    /**
     * Removes one saved relic from the library. An equipped relic is not removed out from under its wearer:
     * unequip it first, then delete it.
     *
     * @param id the saved relic
     * @return the screen afterwards
     */
    public Snapshot deleteRelic(int id) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            int index = relicIndex(id);
            RelicLibraryItemView item = relicLibrary.get(index);
            if (item.equippedBy() != null) {
                throw new IllegalArgumentException("relic " + id + " is equipped by character "
                        + item.equippedBy() + "; unequip it before deleting");
            }
            List<RelicLibraryItemView> next = new ArrayList<>(relicLibrary);
            next.remove(index);
            relicLibrary = List.copyOf(next);
            remember();
            return snapshot();
        }));
    }

    /**
     * Puts one saved relic on a party member for the next battle. One library piece can be worn by only one
     * member; equipping another piece in the same slot replaces the old piece and clears its equipped-by fact.
     *
     * @param id  the saved relic
     * @param cid the party member
     * @return the screen afterwards
     */
    public Snapshot equipRelic(int id, Integer cid) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            if (cid == null) {
                throw new IllegalArgumentException("a character id is required");
            }
            int index = relicIndex(id);
            RelicLibraryItemView item = relicLibrary.get(index);
            if (item.equippedBy() != null && !item.equippedBy().equals(cid)) {
                throw new IllegalArgumentException("relic " + id + " is already equipped by character "
                        + item.equippedBy());
            }
            BattleSession.Loadout target = memberOf(cid);
            if (target == null) {
                throw new IllegalArgumentException("not in the party: " + cid);
            }
            Loadouts.checkRelic(RelicLibrary.request(item), unboundedRelics);

            List<RelicLibraryItemView> library = new ArrayList<>(relicLibrary);
            for (int i = 0; i < library.size(); i++) {
                RelicLibraryItemView other = library.get(i);
                if (other.id() != id && cid.equals(other.equippedBy())
                        && Objects.equals(other.slot(), item.slot())) {
                    library.set(i, RelicLibrary.withEquipped(other, null));
                }
            }
            library.set(index, RelicLibrary.withEquipped(item, cid));

            List<BattleSession.Loadout> next = new ArrayList<>(loadouts.size());
            for (BattleSession.Loadout member : loadouts) {
                if (member.cid() != cid) {
                    next.add(member);
                    continue;
                }
                List<BattleSession.RelicSpec> pieces = new ArrayList<>(member.relics());
                boolean replaced = false;
                for (int i = 0; i < pieces.size(); i++) {
                    if (Objects.equals(pieces.get(i).slot(), item.slot())) {
                        pieces.set(i, Loadouts.relicSpec(RelicLibrary.request(item)));
                        replaced = true;
                        break;
                    }
                }
                if (!replaced) {
                    pieces.add(Loadouts.relicSpec(RelicLibrary.request(item)));
                }
                next.add(withRelics(member, pieces));
            }
            relicLibrary = List.copyOf(library);
            loadouts = List.copyOf(next);
            remember();
            return snapshot();
        }));
    }

    /**
     * Takes a saved relic off the party member wearing it, leaving the piece in the library.
     *
     * @param id the saved relic
     * @return the screen afterwards
     */
    public Snapshot unequipRelic(int id) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            int index = relicIndex(id);
            RelicLibraryItemView item = relicLibrary.get(index);
            if (item.equippedBy() == null) {
                return snapshot();
            }
            int cid = item.equippedBy();
            List<BattleSession.Loadout> next = new ArrayList<>(loadouts.size());
            boolean found = false;
            for (BattleSession.Loadout member : loadouts) {
                if (member.cid() != cid) {
                    next.add(member);
                    continue;
                }
                List<BattleSession.RelicSpec> pieces = new ArrayList<>();
                boolean removed = false;
                for (BattleSession.RelicSpec spec : member.relics()) {
                    if (!removed && Objects.equals(spec.slot(), item.slot()) && RelicLibrary.matches(item, spec)) {
                        removed = true;
                    } else {
                        pieces.add(spec);
                    }
                }
                if (!removed) {
                    throw new IllegalArgumentException("relic " + id + " is not in character " + cid
                            + "'s current loadout");
                }
                found = true;
                next.add(withRelics(member, pieces));
            }
            if (!found) {
                throw new IllegalArgumentException("the relic's wearer is not in the party: " + cid);
            }
            List<RelicLibraryItemView> library = new ArrayList<>(relicLibrary);
            library.set(index, RelicLibrary.withEquipped(item, null));
            relicLibrary = List.copyOf(library);
            loadouts = List.copyOf(next);
            remember();
            return snapshot();
        }));
    }

    /**
     * Builds one saved relic with the engine, whether or not a party member is wearing it. This is read-only:
     * it does not write the save, alter a loadout, publish a snapshot, or touch the running battle. The current
     * unbounded-relic switch applies exactly as it does to the character preview.
     *
     * @param id the saved relic
     * @return the engine's main and sub-attribute values for that piece
     */
    public RelicPreview relicPreview(int id) {
        return run(() -> {
            ensureConfigured();
            RelicLibraryItemView item = relicLibrary.get(relicIndex(id));
            return EquipmentPreview.previewRelic(RelicLibrary.request(item), unboundedRelics);
        });
    }

    /**
     * Names the skill levels the next battle is built at. A character left out keeps the levels it already has.
     *
     * @param wire cid to slot to level, or null to leave every level alone
     * @return the screen afterwards
     */
    public Snapshot levels(Map<Integer, Map<String, Integer>> wire) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            Map<Integer, Map<SkillType, Integer>> next = new LinkedHashMap<>(skillLevels);
            if (wire != null) {
                for (Map.Entry<Integer, Map<String, Integer>> entry : wire.entrySet()) {
                    Map<SkillType, Integer> own = Loadouts.levelsOf(entry.getValue());
                    if (own.isEmpty()) {
                        next.remove(entry.getKey());
                    } else {
                        next.put(entry.getKey(), own);
                    }
                }
            }
            next.keySet().retainAll(new LinkedHashSet<>(partyIds()));
            skillLevels = Map.copyOf(next);
            remember();
            return snapshot();
        }));
    }

    /**
     * Applies a setting for the NEXT battle.
     *
     * @param level     the enemy level, or null to leave it alone
     * @param unbounded whether relics may break the game's own limits, or null to leave that alone
     * @return the screen afterwards
     */
    public Snapshot settings(Integer level, Boolean unbounded) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            if (level != null) {
                if (!BattleSession.enemyLevels().contains(level)) {
                    throw new IllegalArgumentException("no such enemy level: " + level);
                }
                enemyLevel = level;
            }
            if (unbounded != null) {
                unboundedRelics = unbounded;
            }
            remember();
            return snapshot();
        }));
    }

    /**
     * Switches one party member's technique for the NEXT battle.
     *
     * @param cid the character id
     * @return the screen afterwards
     */
    public Snapshot technique(int cid) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            if (!partyIds().contains(cid)) {
                throw new IllegalArgumentException("not in the party: " + cid);
            }
            if (!techniquesOn.remove(cid)) {
                techniquesOn.add(cid);
            } else if (Integer.valueOf(cid).equals(entrant) && entryMethod == EntryMethod.TECHNIQUE) {
                // Turning off the entrant's own technique does not unmake the entrance: the same teammate
                // can still be the active character who enters with a map basic attack.
                entryMethod = EntryMethod.MAP_ATTACK;
            }
            remember();
            return snapshot();
        }));
    }

    /**
     * Equips or removes one party member's 奇缘星魂 for the NEXT battle.
     *
     * @param cid the party character id
     * @param on  whether the EX rank is equipped
     * @return the screen afterwards
     */
    public Snapshot exRank(int cid, boolean on) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            if (!partyIds().contains(cid)) {
                throw new IllegalArgumentException("not in the party: " + cid);
            }
            if (on && !ExRanks.exists(cid)) {
                throw new IllegalArgumentException("character " + cid + " has no 奇缘星魂 to equip");
            }
            List<BattleSession.Loadout> next = new ArrayList<>(loadouts.size());
            for (BattleSession.Loadout member : loadouts) {
                next.add(member.cid() == cid
                        ? new BattleSession.Loadout(member.cid(), member.level(), member.weapon(), member.relics(),
                                on, member.eidolonRank())
                        : member);
            }
            loadouts = List.copyOf(next);
            remember();
            return snapshot();
        }));
    }

    /**
     * Sets how many ordinary Eidolon ranks (星魂) one party member brings into the NEXT battle.
     *
     * <p>The rank is independent of the character's 奇缘星魂 and of the other loadout fields. The engine's range is
     * enforced by {@link BattleSession.Loadout}; the setting is locked while a battle is on screen.
     *
     * @param cid  the party character id
     * @param rank how many ranks are active, 0-6
     * @return the screen afterwards
     */
    public Snapshot eidolon(int cid, int rank) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            if (!partyIds().contains(cid)) {
                throw new IllegalArgumentException("not in the party: " + cid);
            }
            List<BattleSession.Loadout> next = new ArrayList<>(loadouts.size());
            for (BattleSession.Loadout member : loadouts) {
                next.add(member.cid() == cid
                        ? new BattleSession.Loadout(member.cid(), member.level(), member.weapon(), member.relics(),
                                member.exRank(), rank)
                        : member);
            }
            loadouts = List.copyOf(next);
            remember();
            return snapshot();
        }));
    }

    /**
     * States who enters the next battle and how: with their own released technique, or with a map basic
     * attack. The teammate may differ from the characters whose techniques are switched on.
     *
     * @param cid    the entering party member
     * @param method {@code TECHNIQUE} or {@code MAP_ATTACK}
     * @return the screen afterwards
     */
    public Snapshot entrant(int cid, String method) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            EntryMethod parsed;
            try {
                parsed = EntryMethod.valueOf(method);
            } catch (RuntimeException invalid) {
                throw new IllegalArgumentException("the entrance method must be TECHNIQUE or MAP_ATTACK");
            }
            if (!partyIds().contains(cid)) {
                throw new IllegalArgumentException("not in the party: " + cid);
            }
            if (parsed == EntryMethod.TECHNIQUE && !techniquesOn.contains(cid)) {
                throw new IllegalArgumentException(
                        "that teammate's technique is switched off; turn it on or enter by MAP_ATTACK");
            }
            entrant = cid;
            entryMethod = parsed;
            remember();
            return snapshot();
        }));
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
            BattleSession s = requireBattle();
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
            return after(s);
        }));
    }

    /**
     * Drops the choice made for the coming turn.
     *
     * @return the screen afterwards
     */
    public Snapshot forget() {
        return publish(run(() -> {
            BattleSession s = requireBattle();
            s.forgetOrders();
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
            BattleSession s = requireBattle();
            if (!auto && s.awaitingOrders() && !s.hasOrders()) {
                throw new IllegalArgumentException("our turn needs an order before it can be taken");
            }
            s.advance();
            return after(s);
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
            BattleSession s = requireBattle();
            s.insertUltra(member);
            return after(s);
        }));
    }

    /**
     * Steps the log filter.
     *
     * @return the screen afterwards
     */
    public Snapshot filter() {
        return publish(run(() -> {
            requireBattle();
            session.cycleLogFilter();
            return snapshot();
        }));
    }

    // ---------------------------------------------------------------- previews

    /**
     * One character's whole kit, read from the engine's own skill table.
     *
     * @param cid    the character
     * @param levels the levels to read it at, or null for the ones the content declares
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
     * <p>Built on the battle thread like every other engine call, and it never reads or writes the battle: a
     * preview is a question about equipment, not a move in the battle.
     *
     * @param request who it is and its non-relic equipment; its relics come from the library
     * @return the preview
     */
    public PreviewView preview(LoadoutRequest request) {
        return run(() -> {
            try {
                return EquipmentPreview.of(request, relicRequestsFor(request.cid()), unboundedRelics);
            } catch (IllegalArgumentException refused) {
                throw refused;
            } catch (RuntimeException broken) {
                throw new IllegalArgumentException("this equipment cannot be built: " + broken.getMessage(), broken);
            }
        });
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

    /**
     * Reads the settings the engine's own demo battle starts with, once, and keeps them as this server's own.
     *
     * <p>Nothing here is invented: the demo party, its techniques and its enemy level are whatever the session
     * would have opened with, and a battle that is destroyed leaves them standing.
     */
    private void ensureConfigured() {
        if (configured) {
            return;
        }
        if (restoreSaved()) {
            configured = true;
            return;
        }
        BattleSession demo = new BattleSession();
        // There are no preset relics any more: even an engine demo that carried pieces would start with none.
        loadouts = demo.partyLoadouts().stream().map(member -> withRelics(member, List.of())).toList();
        skillLevels = Map.copyOf(demo.partySkillLevels());
        techniquesOn.clear();
        for (int cid : demo.partyIds()) {
            if (demo.techniqueOn(cid)) {
                techniquesOn.add(cid);
            }
        }
        BattleSession.Entry demoEntry = demo.entry();
        entrant = demoEntry == null ? null : demoEntry.cid();
        entryMethod = demoEntry == null ? EntryMethod.TECHNIQUE : demoEntry.method();
        enemyLevel = demo.enemyLevel();
        stageId = demo.stageId();
        unboundedRelics = false;
        relicLibrary = List.of();
        nextRelicId = 1;
        configured = true;
    }

    /** The library index for a saved relic, or an English refusal naming the id. */
    private int relicIndex(int id) {
        for (int i = 0; i < relicLibrary.size(); i++) {
            if (relicLibrary.get(i).id() == id) {
                return i;
            }
        }
        throw new IllegalArgumentException("no such saved relic: " + id);
    }

    /** The next-battle loadout of a party member, or null when the character is not in the party. */
    private BattleSession.Loadout memberOf(int cid) {
        for (BattleSession.Loadout member : loadouts) {
            if (member.cid() == cid) {
                return member;
            }
        }
        return null;
    }

    /** Replaces a member's relics while keeping every other part of that member's loadout. */
    private static BattleSession.Loadout withRelics(BattleSession.Loadout member,
                                                     List<BattleSession.RelicSpec> relics) {
        return new BattleSession.Loadout(member.cid(), member.level(), member.weapon(), List.copyOf(relics),
                member.exRank(), member.eidolonRank());
    }

    /** Writes an edited library piece through to the member currently wearing it. */
    private void replaceEquippedRelic(int cid, RelicLibraryItemView updated) {
        List<BattleSession.Loadout> next = new ArrayList<>(loadouts.size());
        boolean foundMember = false;
        for (BattleSession.Loadout member : loadouts) {
            if (member.cid() != cid) {
                next.add(member);
                continue;
            }
            foundMember = true;
            List<BattleSession.RelicSpec> pieces = new ArrayList<>(member.relics());
            boolean replaced = false;
            for (int i = 0; i < pieces.size(); i++) {
                if (Objects.equals(pieces.get(i).slot(), updated.slot())) {
                    pieces.set(i, Loadouts.relicSpec(RelicLibrary.request(updated)));
                    replaced = true;
                    break;
                }
            }
            if (!replaced) {
                throw new IllegalArgumentException("relic " + updated.id() + " is not on character " + cid
                        + "'s current loadout");
            }
            next.add(withRelics(member, pieces));
        }
        if (!foundMember) {
            throw new IllegalArgumentException("the relic's wearer is not in the party: " + cid);
        }
        loadouts = List.copyOf(next);
    }

    /** The relics the library has equipped on one character, in library id order. */
    private List<RelicRequest> relicRequestsFor(int cid) {
        List<RelicRequest> out = new ArrayList<>();
        for (RelicLibraryItemView item : relicLibrary) {
            if (Objects.equals(item.equippedBy(), Integer.valueOf(cid))) {
                out.add(RelicLibrary.request(item));
            }
        }
        return out;
    }

    /** The library index used to rebuild a whole-party loadout without accepting relic presets from the caller. */
    private Map<Integer, List<RelicRequest>> relicsByCid() {
        Map<Integer, List<RelicRequest>> byCid = new LinkedHashMap<>();
        for (RelicLibraryItemView item : relicLibrary) {
            if (item.equippedBy() != null) {
                byCid.computeIfAbsent(item.equippedBy(), ignored -> new ArrayList<>())
                        .add(RelicLibrary.request(item));
            }
        }
        return byCid;
    }

    /** The ids of the saved relics currently equipped on a party member, for the loadout view. */
    private List<Integer> relicIdsFor(int cid) {
        List<Integer> out = new ArrayList<>();
        for (RelicLibraryItemView item : relicLibrary) {
            if (Objects.equals(item.equippedBy(), Integer.valueOf(cid))) {
                out.add(item.id());
            }
        }
        return out;
    }

    /** A piece whose member left the party is kept in the library but no longer marked equipped. */
    private void clearEquippedOutside(Set<Integer> members) {
        List<RelicLibraryItemView> next = new ArrayList<>(relicLibrary.size());
        for (RelicLibraryItemView item : relicLibrary) {
            if (item.equippedBy() != null && !members.contains(item.equippedBy())) {
                next.add(RelicLibrary.withEquipped(item, null));
            } else {
                next.add(item);
            }
        }
        relicLibrary = List.copyOf(next);
    }

    /**
     * Rebuilds the next battle's settings from the saved file, applying the same validations as the commands that
     * created them. A file from a different version, or one the current data no longer accepts, is declined as a
     * whole so the server can always start on the demo settings.
     */
    private boolean restoreSaved() {
        if (states == null) {
            return false;
        }
        try {
            PersistedBattleState saved = states.read().orElse(null);
            if (saved == null) {
                return false;
            }
            if (saved.version() != PersistedBattleState.CURRENT_VERSION) {
                throw new IllegalArgumentException("unsupported saved settings version: " + saved.version());
            }
            List<LoadoutRequest> requests = saved.loadouts();
            if (requests == null || requests.isEmpty() || requests.size() > PartyPicker.MAX_MEMBERS) {
                throw new IllegalArgumentException("the saved party size is invalid");
            }
            Set<Integer> ids = new LinkedHashSet<>();
            for (LoadoutRequest request : requests) {
                if (request == null || !ids.add(request.cid())) {
                    throw new IllegalArgumentException("the saved party has an empty or duplicate member");
                }
            }
            if (saved.techniques() == null) {
                throw new IllegalArgumentException("the saved technique switches are missing");
            }
            Set<Integer> savedTechniques = new LinkedHashSet<>(saved.techniques());
            if (!ids.containsAll(savedTechniques)) {
                throw new IllegalArgumentException("a saved technique belongs to a non-member");
            }
            if (!BattleSession.enemyLevels().contains(saved.enemyLevel())) {
                throw new IllegalArgumentException("the saved enemy level is not offered by the engine");
            }
            if (saved.stageId() != null && !EndgameModes.hasStage(saved.stageId())) {
                throw new IllegalArgumentException("the saved stage is not in the endgame catalog");
            }
            if (saved.entryMethod() == null) {
                throw new IllegalArgumentException("the saved entrance method is missing");
            }
            EntryMethod savedMethod = EntryMethod.valueOf(saved.entryMethod());
            if (saved.entrant() != null && !ids.contains(saved.entrant())) {
                throw new IllegalArgumentException("the saved entrant is not a party member");
            }
            Map<Integer, Map<SkillType, Integer>> savedLevels = new LinkedHashMap<>(Loadouts.levelsOf(requests));
            savedLevels.keySet().retainAll(ids);
            if (saved.relicLibrary() == null) {
                throw new IllegalArgumentException("the saved relic library is missing");
            }
            List<RelicLibraryItemView> savedLibrary = new ArrayList<>();
            Map<Integer, List<RelicRequest>> relicsByCid = new LinkedHashMap<>();
            Set<Integer> relicIds = new LinkedHashSet<>();
            Set<String> wornSlots = new LinkedHashSet<>();
            int maxId = 0;
            for (RelicLibraryItemView item : saved.relicLibrary()) {
                if (item == null || item.id() <= 0 || !relicIds.add(item.id()) || item.subs() == null) {
                    throw new IllegalArgumentException("the saved relic library has an invalid piece or id");
                }
                // Validate with the engine's lifted ceilings: a piece created while relics were unbounded must
                // remain readable even if the switch is currently off.
                Loadouts.checkRelic(RelicLibrary.request(item), true);
                if (item.equippedBy() != null) {
                    if (!ids.contains(item.equippedBy())) {
                        throw new IllegalArgumentException("a saved relic is equipped by a character outside "
                                + "the saved party");
                    }
                    if (!wornSlots.add(item.equippedBy() + "|" + item.slot())) {
                        throw new IllegalArgumentException("two saved relics claim the same worn slot");
                    }
                    relicsByCid.computeIfAbsent(item.equippedBy(), ignored -> new ArrayList<>())
                            .add(RelicLibrary.request(item));
                }
                maxId = Math.max(maxId, item.id());
                savedLibrary.add(item);
            }
            if (saved.nextRelicId() <= maxId) {
                throw new IllegalArgumentException("the saved relic id counter is invalid");
            }
            List<BattleSession.Loadout> savedLoadouts = List.copyOf(
                    Loadouts.of(requests, relicsByCid, saved.unboundedRelics()));
            nextRelicId = saved.nextRelicId();

            loadouts = savedLoadouts;
            skillLevels = Map.copyOf(savedLevels);
            relicLibrary = List.copyOf(savedLibrary);
            techniquesOn.clear();
            techniquesOn.addAll(savedTechniques);
            entrant = saved.entrant();
            entryMethod = savedMethod;
            enemyLevel = saved.enemyLevel();
            stageId = saved.stageId();
            unboundedRelics = saved.unboundedRelics();
            settleEntry();
            return true;
        } catch (Exception broken) {
            log.warn("Could not restore saved battle settings; using the demo settings", broken);
            return false;
        }
    }

    /** Writes this configuration after a successful command; a failed write is logged by the store. */
    private void remember() {
        if (states != null) {
            states.write(persistedState());
        }
    }

    /** The current configuration in the wire shape the file keeps. */
    private PersistedBattleState persistedState() {
        List<LoadoutRequest> requests = new ArrayList<>();
        for (BattleSession.Loadout member : loadouts) {
            Map<String, Integer> levels = new LinkedHashMap<>();
            Map<SkillType, Integer> own = skillLevels.get(member.cid());
            if (own != null) {
                own.forEach((slot, level) -> levels.put(slot.name(), level));
            }
            BattleSession.WeaponSpec weapon = member.weapon();
            WeaponRequest weaponRequest = weapon == null ? null
                    : new WeaponRequest(weapon.wid(), weapon.level(), weapon.promoted(), weapon.rank());
            requests.add(new LoadoutRequest(member.cid(), member.level(), weaponRequest, levels,
                    member.exRank(), member.eidolonRank()));
        }
        return new PersistedBattleState(PersistedBattleState.CURRENT_VERSION, requests,
                List.copyOf(techniquesOn), entrant, entryMethod.name(), enemyLevel, stageId, unboundedRelics,
                List.copyOf(relicLibrary), nextRelicId);
    }

    /**
     * Keeps the chosen entrance applicable after the party or its technique switches changed. An entrance
     * that is still valid is left alone; otherwise prefer a teammate whose technique is on, falling back to
     * the first party member entering by map basic attack.
     */
    private void settleEntry() {
        List<Integer> ids = partyIds();
        if (ids.isEmpty()) {
            entrant = null;
            return;
        }
        boolean stillApplies = entrant != null && ids.contains(entrant)
                && (entryMethod != EntryMethod.TECHNIQUE || techniquesOn.contains(entrant));
        if (stillApplies) {
            return;
        }
        boolean sameEntrant = entrant != null && ids.contains(entrant);
        for (int cid : ids) {
            if (techniquesOn.contains(cid) && !sameEntrant) {
                entrant = cid;
                entryMethod = EntryMethod.TECHNIQUE;
                return;
            }
        }
        if (sameEntrant) {
            entryMethod = EntryMethod.MAP_ATTACK;
            return;
        }
        entrant = ids.get(0);
        entryMethod = techniquesOn.contains(entrant) ? EntryMethod.TECHNIQUE : EntryMethod.MAP_ATTACK;
    }

    /** The battle on screen, which has to exist and still be going for a command to mean anything. */
    private BattleSession requireBattle() {
        ensureConfigured();
        BattleSession s = session;
        if (s == null) {
            throw new IllegalArgumentException("no battle is running; open one and start it");
        }
        if (s.isOver()) {
            throw new IllegalArgumentException("the battle is over");
        }
        return s;
    }

    /** A running or finished battle holds the party, the equipment, the levels and the settings where they are. */
    private void requireUnlocked() {
        if (session != null) {
            throw new IllegalArgumentException("the battle is running; close it before changing the party, "
                    + "the equipment, the skill levels or the settings");
        }
    }

    /** What a command leaves behind, and the moment a finished battle starts counting down to its destruction. */
    private Snapshot after(BattleSession s) {
        Snapshot shot = snapshot();
        if (s.isOver()) {
            scheduleDestroy();
        }
        return shot;
    }

    /**
     * Destroys a finished battle after it has been on screen long enough to read its verdict.
     *
     * <p>Keyed by the generation, so a battle that was closed or started again in the meantime is never touched by
     * an older countdown.
     */
    private void scheduleDestroy() {
        long at = generation;
        actor.schedule(() -> {
            if (generation == at && session != null) {
                session = null;
                opened = false;
                generation++;
                publish(snapshot());
            }
        }, OVER_LINGER_SECONDS, TimeUnit.SECONDS);
    }

    private List<Integer> partyIds() {
        return loadouts.stream().map(BattleSession.Loadout::cid).toList();
    }

    /** Every unit a command may name, by the id the wire uses. */
    private Map<String, CanHit> addressable() {
        BattleSession s = requireBattle();
        Map<String, CanHit> byId = new LinkedHashMap<>();
        List<Character> party = s.party();
        for (int i = 0; i < party.size(); i++) {
            byId.put("party:" + i, party.get(i));
        }
        List<Enemy> foes = s.enemies();
        for (int i = 0; i < foes.size(); i++) {
            byId.put("enemy:" + i, foes.get(i));
        }
        List<Summon> called = s.summons();
        for (int i = 0; i < called.size(); i++) {
            byId.put("summon:" + i, called.get(i));
        }
        return byId;
    }

    private Snapshot snapshot() {
        ensureConfigured();
        BattleSession s = session;
        if (s == null) {
            return unbuilt();
        }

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

        // What our side summoned -- a memosprite acts on the axis, so it needs a card on the field too.
        List<Summon> called = s.summons();
        List<UnitView> summoned = new ArrayList<>();
        for (int i = 0; i < called.size(); i++) {
            ids.put(called.get(i), "summon:" + i);
            summoned.add(unit(s, "summon", i, called.get(i)));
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

        String phase = s.isOver() ? Phase.OVER.name() : Phase.RUNNING.name();
        BattleSession.Entry runningEntry = s.entry();
        Integer shownEntrant = runningEntry == null ? entrant : runningEntry.cid();
        String shownEntryMethod = (runningEntry == null ? entryMethod : runningEntry.method()).name();
        return new Snapshot(
                s.status().name(), s.isOver(), s.hasStarted(),
                s.awaitingOrders(), s.hasOrders(),
                s.round(), s.turnsTaken(), s.skillPoints(), s.maxSkillPoints(),
                s.nextActorName(), s.lastActor(), s.lastAction(), s.notice(),
                ours, theirs, summoned, axis, skills, s.membersWithAReadyUltimate(),
                log, opening, s.trimmedLogEntries(), s.logFilter().label(),
                partyIds(), PartyPicker.MAX_MEMBERS,
                techniques(), shownEntrant, shownEntryMethod,
                enemyLevel, BattleSession.enemyLevels(), loadoutsOf(), unboundedRelics,
                exRanks(),
                phase, true,
                stageId, s.wave(), s.waveCount(), s.roundLimit(), s.roundsLeft(),
                s.nextTurnIsFree(), s.nextTurnIsExtraTurn(), List.copyOf(relicLibrary));
    }

    /** The screen while no battle is built: the party and the settings it would start with, and nothing else. */
    private Snapshot unbuilt() {
        String phase = opened ? Phase.ARMED.name() : Phase.IDLE.name();
        return new Snapshot(
                phase, false, false,
                false, false,
                0, 0, 0, 0,
                "", "", "", "",
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
                List.of(), List.of(), 0, "all",
                partyIds(), PartyPicker.MAX_MEMBERS,
                techniques(), entrant, entryMethod.name(),
                enemyLevel, BattleSession.enemyLevels(), loadoutsOf(), unboundedRelics,
                exRanks(),
                phase, false,
                stageId, 0, 0, null, null, false, false, List.copyOf(relicLibrary));
    }

    /** One technique switch per party member, named the way the camps draw it. */
    private List<TechniqueView> techniques() {
        Map<Integer, String> names = new LinkedHashMap<>();
        for (PartyPicker.Choice choice : PartyPicker.roster()) {
            names.put(choice.id(), choice.name());
        }
        List<TechniqueView> out = new ArrayList<>();
        for (int cid : partyIds()) {
            out.add(new TechniqueView(cid, names.getOrDefault(cid, "#" + cid), Names.of(cid),
                    techniquesOn.contains(cid)));
        }
        return out;
    }

    /** What the party wears, for the equipment screen. */
    private List<LoadoutView> loadoutsOf() {
        List<LoadoutView> out = new ArrayList<>();
        for (BattleSession.Loadout member : loadouts) {
            BattleSession.WeaponSpec weapon = member.weapon();
            Map<SkillType, Integer> levels = skillLevels.get(member.cid());
            Map<String, Integer> wireLevels = new LinkedHashMap<>();
            if (levels != null) {
                levels.forEach((slot, level) -> wireLevels.put(slot.name(), level));
            }
            out.add(new LoadoutView(member.cid(), member.level(),
                    weapon == null ? null : weapon.wid(),
                    weapon == null ? null : weapon.level(),
                    weapon != null && weapon.promoted(),
                    weapon == null ? null : weapon.rank(),
                    relicIdsFor(member.cid()), wireLevels, member.exRank(), member.eidolonRank()));
        }
        return out;
    }

    /** The EX ranks the current party can equip, with their current switch. */
    private List<ExRankChoiceView> exRanks() {
        Map<Integer, String> names = new LinkedHashMap<>();
        for (PartyPicker.Choice choice : PartyPicker.roster()) {
            names.put(choice.id(), choice.name());
        }
        List<ExRankChoiceView> out = new ArrayList<>();
        for (BattleSession.Loadout member : loadouts) {
            ExRanks.ExRank rank = ExRanks.of(member.cid());
            if (rank != null) {
                out.add(new ExRankChoiceView(member.cid(), names.getOrDefault(member.cid(), "#" + member.cid()),
                        Names.of(member.cid()), rank.name().chinese(), rank.desc().chinese(), member.exRank()));
            }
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
        int hpBars = 1;
        int hpBarIndex = 0;
        boolean gluttony = false;
        String gluttonyState = "";
        boolean gluttonyArmed = false;
        double killMarkRatio = 0;
        double killThreshold = 0;
        int extraActions = 0;
        int extraActionsLeft = 0;
        if (who instanceof Enemy foe) {
            toughness = foe.getStance();
            maxToughness = foe.getMaxStance();
            toughnessBars = foe.getStanceCount();
            broken = foe.isBroken();
            toughnessElement = name(foe.getStanceType());
            weaknesses = weaknessesOf(foe);
            hpBars = s.hpBarCount(foe);
            hpBarIndex = s.hpBarIndex(foe);
            BattleSession.Gluttony lock = s.gluttony(foe);
            if (lock != null) {
                gluttony = true;
                gluttonyState = lock.disabled() ? "DISABLED" : (lock.firstTriggered() ? "ACTIVATED" : "NORMAL");
                gluttonyArmed = lock.eligible();
                killMarkRatio = lock.dirtyRatio();
                killThreshold = lock.killThreshold();
            }
            extraActions = s.extraActionsPerTurn(foe);
            extraActionsLeft = s.extraActionsRemaining(foe);
        }
        String element = "";
        // A character is drawn by its English name in the camps and in the battle log; its Chinese name is in
        // the data, and an enemy or a summon already carries a Chinese one.
        String nameCn = "";
        if (who instanceof Character hero) {
            element = name(hero.getElement());
            nameCn = Names.of(hero.getCid());
        }
        return new UnitView(camp, index, who.getName(), nameCn, who.isDeath(),
                who.getCurrentHp(), who.getMaxHp(), who.getShield(),
                hpBars, hpBarIndex,
                gluttony, gluttonyState, gluttonyArmed, killMarkRatio, killThreshold,
                extraActions, extraActionsLeft,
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
