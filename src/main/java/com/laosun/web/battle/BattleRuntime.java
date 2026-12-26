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
import com.laosun.web.battle.Views.CharacterView;
import com.laosun.web.battle.Views.CreateCharacterRequest;
import com.laosun.web.battle.Views.ExRankChoiceView;
import com.laosun.web.battle.Views.LoadoutRequest;
import com.laosun.web.battle.Views.LogView;
import com.laosun.web.battle.Views.PreviewView;
import com.laosun.web.battle.Views.RelicFilterRequest;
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
import java.util.concurrent.ThreadLocalRandom;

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

    /** Every created character copy, including copies currently outside the party. */
    private List<StoredCharacter> characters = List.of();

    /** The character ids chosen for the next battle, in slot order; each names one saved copy. */
    private List<Integer> party = List.of();

    /** The next character-copy id to hand out, persisted so a deleted id is never reused. */
    private int nextCharacterId = 1;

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
        return start(null);
    }

    /**
     * Starts the open battle. A null seed asks for a fresh random 64-bit seed; an explicit seed makes the battle
     * reproducible. The snapshot reports the seed actually used as a decimal string, since JavaScript would round
     * a full-width long carried as a number.
     *
     * @param requestedSeed the seed for this battle, or null for a random long
     * @return the screen afterwards, with its {@code seed} when the battle was created
     */
    public Snapshot start(Long requestedSeed) {
        return publish(run(() -> {
            ensureConfigured();
            if (session != null) {
                throw new IllegalArgumentException("a battle is already running; close it first");
            }
            if (!opened) {
                throw new IllegalArgumentException("no battle is open; open one before starting it");
            }
            if (party.isEmpty()) {
                throw new IllegalArgumentException("a battle needs at least one party member");
            }
            List<BattleSession.Loadout> members = partyLoadouts();
            Set<Integer> techniques = new LinkedHashSet<>();
            Map<Integer, Map<SkillType, Integer>> levels = new LinkedHashMap<>();
            for (int id : party) {
                StoredCharacter member = character(id);
                if (member.techniqueOn()) {
                    techniques.add(member.cid());
                }
                Map<SkillType, Integer> own = Loadouts.levelsOf(member.skillLevels());
                if (!own.isEmpty()) {
                    levels.put(member.cid(), own);
                }
            }
            BattleSession.Entry engineEntry = entrant == null ? null
                    : new BattleSession.Entry(character(entrant).cid(), entryMethod);
            long chosenSeed = requestedSeed == null ? ThreadLocalRandom.current().nextLong() : requestedSeed;
            BattleSession built = new BattleSession();
            try {
                built.seed(chosenSeed);
                built.unboundedRelics(unboundedRelics);
                built.enemyLevel(enemyLevel);
                built.stage(stageId);
                built.resetWithLoadouts(members, techniques, levels, engineEntry);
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
     * Names the party the next battle is built with. The ids name created character copies, not game-data
     * templates; leaving the party keeps a copy and its equipment in the roster.
     *
     * <p>Two saved copies may share a template and keep independent equipment. One battle party still takes
     * at most one copy of a template, because the engine addresses techniques and entrances by template id.
     *
     * @param ids        the created character ids, in slot order
     * @param techniques the created character ids whose technique is declared, or null for every member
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
            Set<Integer> copies = new LinkedHashSet<>();
            Set<Integer> templates = new LinkedHashSet<>();
            for (Integer id : ids) {
                if (id == null || !copies.add(id)) {
                    throw new IllegalArgumentException("a party cannot hold the same character copy twice");
                }
                StoredCharacter chosen = character(id);
                if (!templates.add(chosen.cid())) {
                    throw new IllegalArgumentException("a party cannot hold the same character twice");
                }
            }
            List<StoredCharacter> next = new ArrayList<>(characters.size());
            for (StoredCharacter saved : characters) {
                boolean on = copies.contains(saved.id())
                        && (techniques == null || techniques.contains(saved.id()));
                next.add(withTechniques(saved, copies.contains(saved.id()) ? on : saved.techniqueOn()));
            }
            characters = List.copyOf(next);
            party = List.copyOf(ids);
            settleEntry();
            remember();
            return snapshot();
        }));
    }

    /**
     * Updates the non-relic configuration of created characters. The characters keep their ids and templates;
     * leaving a character out leaves it untouched, and neither the roster nor the party order changes. Relics
     * are not accepted here: they are equipped through the relic library commands on a character copy id.
     *
     * @param requests the created characters and their new level, light cone, skills and ranks
     * @return the screen afterwards
     */
    public Snapshot loadouts(List<LoadoutRequest> requests) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            if (requests == null || requests.isEmpty()) {
                throw new IllegalArgumentException("at least one character configuration is required");
            }
            List<StoredCharacter> next = new ArrayList<>(characters);
            Set<Integer> updatedIds = new LinkedHashSet<>();
            for (LoadoutRequest request : requests) {
                if (request == null || !updatedIds.add(request.characterId())) {
                    throw new IllegalArgumentException("a character configuration was repeated or missing its id");
                }
                int index = characterIndex(request.characterId());
                next.set(index, configured(next.get(index), request));
            }
            characters = List.copyOf(next);
            settleEntry();
            remember();
            return snapshot();
        }));
    }

    // -------------------------------------------------------------- characters

    /**
     * Reads every created character, whether or not it is in the party. This includes copies that share one
     * game-data template: each has its own id and its own equipment.
     *
     * @return the complete roster in creation order
     */
    public List<CharacterView> characters() {
        return run(() -> {
            ensureConfigured();
            return charactersOf();
        });
    }

    /**
     * Creates one more independent copy of a game-data character. The new copy starts at the picked level with
     * no light cone or relics and does not enter the party by itself. A template may be created repeatedly.
     *
     * @param request the game-data template and optional starting level
     * @return the screen afterwards, including the new character in {@code characters}
     */
    public Snapshot createCharacter(CreateCharacterRequest request) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            if (request == null) {
                throw new IllegalArgumentException("a character template is required");
            }
            PartyPicker.Choice choice = rosterChoice(request.cid());
            if (nextCharacterId < 1 || nextCharacterId == Integer.MAX_VALUE) {
                throw new IllegalArgumentException("the character roster cannot allocate another id");
            }
            int level = request.level() == null ? BattleSession.pickedLevel() : request.level();
            if (level < 1) {
                throw new IllegalArgumentException("a character level must be at least 1");
            }
            int id = nextCharacterId++;
            List<StoredCharacter> next = new ArrayList<>(characters);
            next.add(new StoredCharacter(id, choice.id(), level, null, Map.of(), false, 0, true));
            characters = List.copyOf(next);
            remember();
            return snapshot();
        }));
    }

    /**
     * Deletes one created character. Its equipped relics return to the library unequipped, and it leaves the
     * party; other copies of the same template keep their own configuration undisturbed.
     *
     * @param id the created character id
     * @return the screen afterwards
     */
    public Snapshot deleteCharacter(int id) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            int index = characterIndex(id);
            List<StoredCharacter> next = new ArrayList<>(characters);
            next.remove(index);
            characters = List.copyOf(next);
            party = party.stream().filter(member -> member != id).toList();
            List<RelicLibraryItemView> library = new ArrayList<>(relicLibrary.size());
            for (RelicLibraryItemView item : relicLibrary) {
                library.add(Objects.equals(item.equippedBy(), Integer.valueOf(id))
                        ? RelicLibrary.withEquipped(item, null) : item);
            }
            relicLibrary = List.copyOf(library);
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
     * Reads only the saved relics matching every active criterion. Alternatives inside one criterion share an
     * OR; the active criteria intersect. This changes nothing and keeps the library's stable item order.
     *
     * @param filter the combined filter, or null for every piece
     * @return the matching pieces
     */
    public List<RelicLibraryItemView> filterRelics(RelicFilterRequest filter) {
        return run(() -> {
            ensureConfigured();
            return RelicFilter.apply(relicLibrary, filter);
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
     * Imports relic pieces converted from a reliquary-archiver export. The whole batch is validated before any
     * id is allocated or any library entry changes. Imported pieces start unequipped.
     *
     * @param requests the converted pieces, in archive order
     * @param mode     {@code overwrite} to replace the whole library, or {@code append} to keep every existing
     *                 piece and add the imported pieces beside them, even when they describe the same roll
     * @return the screen afterwards
     */
    public Snapshot importRelics(List<RelicRequest> requests, String mode) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            boolean overwrite;
            if ("overwrite".equalsIgnoreCase(mode)) {
                overwrite = true;
            } else if ("append".equalsIgnoreCase(mode)) {
                overwrite = false;
            } else {
                throw new IllegalArgumentException("the relic import mode must be overwrite or append");
            }
            if (requests == null) {
                throw new IllegalArgumentException("the relic import has no pieces");
            }
            long afterIds = (long) nextRelicId + requests.size();
            if (nextRelicId < 1 || afterIds > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("the relic library cannot allocate enough ids for this import");
            }
            List<RelicLibraryItemView> imported = new ArrayList<>(requests.size());
            int cursor = nextRelicId;
            for (RelicRequest request : requests) {
                Loadouts.checkRelic(request, false);
                imported.add(RelicLibrary.view(cursor++, request, null));
            }
            List<RelicLibraryItemView> next = overwrite
                    ? new ArrayList<>(imported)
                    : new ArrayList<>(relicLibrary);
            if (!overwrite) {
                next.addAll(imported);
            }
            relicLibrary = List.copyOf(next);
            nextRelicId = cursor;
            remember();
            return snapshot();
        }));
    }

    /**
     * Imports archived characters together with their equipped light cones and relics. In overwrite mode the
     * whole existing roster and relic library are replaced; the previous party is mapped to the imported copies
     * of the same templates where they exist. In append mode every imported character and piece is added beside
     * the existing ones. The imported copies start outside the party unless the overwrite mapping puts them in it.
     *
     * @param archive characters, light cones and relics parsed from one reliquary-archiver export
     * @param mode    {@code overwrite} or {@code append}
     * @return the screen afterwards
     */
    public Snapshot importAccount(ReliquaryArchive.ArchivedAccount archive, String mode) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            boolean overwrite;
            if ("overwrite".equalsIgnoreCase(mode)) {
                overwrite = true;
            } else if ("append".equalsIgnoreCase(mode)) {
                overwrite = false;
            } else {
                throw new IllegalArgumentException("the archive import mode must be overwrite or append");
            }
            if (archive == null) {
                throw new IllegalArgumentException("the archive import has no data");
            }
            long afterCharacters = (long) nextCharacterId + archive.characters().size();
            long afterRelics = (long) nextRelicId + archive.relics().size();
            if (nextCharacterId < 1 || afterCharacters > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("the character roster cannot allocate enough ids for this import");
            }
            if (nextRelicId < 1 || afterRelics > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("the relic library cannot allocate enough ids for this import");
            }

            List<StoredCharacter> importedCharacters = new ArrayList<>(archive.characters().size());
            Map<Integer, Integer> copiesByTemplate = new LinkedHashMap<>();
            int characterCursor = nextCharacterId;
            for (ReliquaryArchive.ArchivedCharacter entry : archive.characters()) {
                rosterChoice(entry.cid());
                Map<SkillType, Integer> requestedLevels = Loadouts.levelsOf(entry.skillLevels());
                if (entry.exRank() && !ExRanks.exists(entry.cid())) {
                    throw new IllegalArgumentException("character " + entry.cid()
                            + " has no 奇缘星魂 to equip");
                }
                BattleSession.Loadout loadout = new BattleSession.Loadout(entry.cid(), entry.level(), null,
                        List.of(), entry.exRank(), entry.eidolonRank());
                BattleSession.characterOf(loadout, requestedLevels);
                int id = characterCursor++;
                copiesByTemplate.put(entry.cid(), id);
                importedCharacters.add(new StoredCharacter(id, entry.cid(), entry.level(), entry.weapon(),
                        entry.skillLevels(), entry.exRank(), entry.eidolonRank(), true));
            }

            List<RelicLibraryItemView> importedRelics = new ArrayList<>(archive.relics().size());
            Set<String> wornSlots = new LinkedHashSet<>();
            int relicCursor = nextRelicId;
            for (ReliquaryArchive.ArchivedRelic entry : archive.relics()) {
                Loadouts.checkRelic(entry.request(), false);
                Integer equippedBy = entry.ownerCid() == null ? null : copiesByTemplate.get(entry.ownerCid());
                if (entry.ownerCid() != null && equippedBy == null) {
                    throw new IllegalArgumentException("relic owner " + entry.ownerCid()
                            + " is not among the imported characters");
                }
                if (equippedBy != null && !wornSlots.add(equippedBy + "|" + entry.request().slot())) {
                    throw new IllegalArgumentException("two imported relics claim the same slot on one character");
                }
                importedRelics.add(RelicLibrary.view(relicCursor++, entry.request(), equippedBy));
            }

            List<StoredCharacter> nextCharacters = new ArrayList<>(overwrite ? List.of() : characters);
            nextCharacters.addAll(importedCharacters);
            List<Integer> nextParty;
            if (overwrite) {
                List<Integer> previousTemplates = party.stream().map(id -> character(id).cid()).toList();
                nextParty = previousTemplates.stream().map(copiesByTemplate::get)
                        .filter(Objects::nonNull).toList();
            } else {
                nextParty = party;
            }
            List<RelicLibraryItemView> nextLibrary = new ArrayList<>(overwrite ? List.of() : relicLibrary);
            nextLibrary.addAll(importedRelics);

            characters = List.copyOf(nextCharacters);
            party = List.copyOf(nextParty);
            relicLibrary = List.copyOf(nextLibrary);
            nextCharacterId = characterCursor;
            nextRelicId = relicCursor;
            settleEntry();
            remember();
            return snapshot();
        }));
    }

    /**
     * Puts one saved relic on one created character. The target is named by its own id, so two copies of the
     * same template wear their relics independently. The character need not be in the party. One library piece
     * can be worn by only one character; equipping another piece in the same slot clears the replaced piece's
     * equipped-by fact.
     *
     * @param id          the saved relic
     * @param characterId the created character that wears it
     * @return the screen afterwards
     */
    public Snapshot equipRelic(int id, Integer characterId) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            if (characterId == null) {
                throw new IllegalArgumentException("a character id is required");
            }
            character(characterId);
            int index = relicIndex(id);
            RelicLibraryItemView item = relicLibrary.get(index);
            if (item.equippedBy() != null && !item.equippedBy().equals(characterId)) {
                throw new IllegalArgumentException("relic " + id + " is already equipped by character "
                        + item.equippedBy());
            }
            Loadouts.checkRelic(RelicLibrary.request(item), unboundedRelics);

            List<RelicLibraryItemView> library = new ArrayList<>(relicLibrary);
            for (int i = 0; i < library.size(); i++) {
                RelicLibraryItemView other = library.get(i);
                if (other.id() != id && characterId.equals(other.equippedBy())
                        && Objects.equals(other.slot(), item.slot())) {
                    library.set(i, RelicLibrary.withEquipped(other, null));
                }
            }
            library.set(index, RelicLibrary.withEquipped(item, characterId));
            relicLibrary = List.copyOf(library);
            remember();
            return snapshot();
        }));
    }

    /**
     * Takes a saved relic off the character wearing it, leaving the piece in the library.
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
            List<RelicLibraryItemView> library = new ArrayList<>(relicLibrary);
            library.set(index, RelicLibrary.withEquipped(item, null));
            relicLibrary = List.copyOf(library);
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
            return previewOf(relicLibrary.get(relicIndex(id)));
        });
    }

    /**
     * Builds several saved relics with the engine in one read-only call, so a page can fetch every preview it
     * needs without one request per piece. Duplicate ids are answered once; the result keeps first-request order.
     * Every id must exist and every piece must be buildable, otherwise the whole call is refused without changing
     * anything.
     *
     * @param ids the saved relic ids to preview, in the desired result order
     * @return id to engine main and sub-attribute values, in first-request order
     */
    public Map<Integer, RelicPreview> relicPreviews(List<Integer> ids) {
        return run(() -> {
            ensureConfigured();
            if (ids == null) {
                throw new IllegalArgumentException("a list of relic ids is required");
            }
            Map<Integer, RelicPreview> out = new LinkedHashMap<>();
            for (Integer id : ids) {
                if (id == null) {
                    throw new IllegalArgumentException("a relic preview id cannot be null");
                }
                if (out.containsKey(id)) {
                    continue;
                }
                out.put(id, previewOf(relicLibrary.get(relicIndex(id))));
            }
            return java.util.Collections.unmodifiableMap(out);
        });
    }

    private RelicPreview previewOf(RelicLibraryItemView item) {
        return EquipmentPreview.previewRelic(RelicLibrary.request(item), unboundedRelics);
    }

    /**
     * Names the skill levels the next battle is built at for each created character. A character left out
     * keeps the levels it already has.
     *
     * @param wire character id to slot to level, or null to leave every level alone
     * @return the screen afterwards
     */
    public Snapshot levels(Map<Integer, Map<String, Integer>> wire) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            List<StoredCharacter> next = new ArrayList<>(characters);
            if (wire != null) {
                for (Map.Entry<Integer, Map<String, Integer>> entry : wire.entrySet()) {
                    int index = characterIndex(entry.getKey());
                    Loadouts.levelsOf(entry.getValue());
                    StoredCharacter previous = next.get(index);
                    Map<String, Integer> own = entry.getValue() == null ? Map.of()
                            : Map.copyOf(entry.getValue());
                    next.set(index, new StoredCharacter(previous.id(), previous.cid(), previous.level(),
                            previous.weapon(), own, previous.exRank(), previous.eidolonRank(),
                            previous.techniqueOn()));
                }
            }
            characters = List.copyOf(next);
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
     * Switches one created character's technique for the NEXT battle.
     *
     * @param characterId the created character id
     * @return the screen afterwards
     */
    public Snapshot technique(int characterId) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            StoredCharacter current = character(characterId);
            boolean on = !current.techniqueOn();
            if (!on && Integer.valueOf(characterId).equals(entrant) && entryMethod == EntryMethod.TECHNIQUE) {
                // Turning off the entrant's own technique does not unmake the entrance: the same teammate
                // can still be the active character who enters with a map basic attack.
                entryMethod = EntryMethod.MAP_ATTACK;
            }
            setCharacter(withTechniques(current, on));
            remember();
            return snapshot();
        }));
    }

    /**
     * Equips or removes one created character's 奇缘星魂 for the NEXT battle.
     *
     * @param characterId the created character id
     * @param on          whether the EX rank is equipped
     * @return the screen afterwards
     */
    public Snapshot exRank(int characterId, boolean on) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            StoredCharacter current = character(characterId);
            if (on && !ExRanks.exists(current.cid())) {
                throw new IllegalArgumentException("character " + current.cid()
                        + " has no 奇缘星魂 to equip");
            }
            setCharacter(withConfig(current, current.level(), current.weapon(), current.skillLevels(), on,
                    current.eidolonRank()));
            remember();
            return snapshot();
        }));
    }

    /**
     * Sets how many ordinary Eidolon ranks (星魂) one created character brings into the NEXT battle.
     *
     * <p>The rank is independent of the character's 奇缘星魂 and of the other loadout fields. The engine's range is
     * enforced by {@link BattleSession.Loadout}; the setting is locked while a battle is on screen.
     *
     * @param characterId the created character id
     * @param rank        how many ranks are active, 0-6
     * @return the screen afterwards
     */
    public Snapshot eidolon(int characterId, int rank) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            StoredCharacter current = character(characterId);
            new BattleSession.Loadout(current.cid(), current.level(), null, List.of(), current.exRank(), rank);
            setCharacter(withConfig(current, current.level(), current.weapon(), current.skillLevels(),
                    current.exRank(), rank));
            remember();
            return snapshot();
        }));
    }

    /**
     * States who enters the next battle and how: with their own released technique, or with a map basic
     * attack. The teammate may differ from the characters whose techniques are switched on.
     *
     * @param characterId the entering created character id
     * @param method      {@code TECHNIQUE} or {@code MAP_ATTACK}
     * @return the screen afterwards
     */
    public Snapshot entrant(int characterId, String method) {
        return publish(run(() -> {
            ensureConfigured();
            requireUnlocked();
            EntryMethod parsed;
            try {
                parsed = EntryMethod.valueOf(method);
            } catch (RuntimeException invalid) {
                throw new IllegalArgumentException("the entrance method must be TECHNIQUE or MAP_ATTACK");
            }
            if (!party.contains(characterId)) {
                throw new IllegalArgumentException("not in the party: " + characterId);
            }
            if (parsed == EntryMethod.TECHNIQUE && !character(characterId).techniqueOn()) {
                throw new IllegalArgumentException(
                        "that teammate's technique is switched off; turn it on or enter by MAP_ATTACK");
            }
            entrant = characterId;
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
     * @param request which created character and its non-relic equipment; its relics come from the library
     * @return the preview
     */
    public PreviewView preview(LoadoutRequest request) {
        return run(() -> {
            try {
                int index = characterIndex(request.characterId());
                StoredCharacter updated = configured(characters.get(index), request);
                return EquipmentPreview.of(updated, relicRequestsFor(updated.id()), unboundedRelics);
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
        // Seed one independent character copy per demo slot. There are no preset relics: even an engine demo
        // that carried pieces would start with none.
        List<StoredCharacter> seeded = new ArrayList<>();
        List<Integer> seededParty = new ArrayList<>();
        Map<Integer, Integer> copyByTemplate = new LinkedHashMap<>();
        int copyId = 1;
        for (BattleSession.Loadout member : demo.partyLoadouts()) {
            Map<String, Integer> levels = new LinkedHashMap<>();
            Map<SkillType, Integer> own = demo.partySkillLevels().get(member.cid());
            if (own != null) {
                own.forEach((slot, level) -> levels.put(slot.name(), level));
            }
            int id = copyId++;
            seeded.add(new StoredCharacter(id, member.cid(), member.level(), wireWeapon(member.weapon()),
                    Map.copyOf(levels), member.exRank(), member.eidolonRank(), demo.techniqueOn(member.cid())));
            seededParty.add(id);
            copyByTemplate.put(member.cid(), id);
        }
        characters = List.copyOf(seeded);
        party = List.copyOf(seededParty);
        nextCharacterId = copyId;
        BattleSession.Entry demoEntry = demo.entry();
        entrant = demoEntry == null ? null : copyByTemplate.get(demoEntry.cid());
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

    /** The saved copy with this character id, or an English refusal naming it. */
    private StoredCharacter character(int id) {
        return characters.get(characterIndex(id));
    }

    private int characterIndex(int id) {
        for (int i = 0; i < characters.size(); i++) {
            if (characters.get(i).id() == id) {
                return i;
            }
        }
        throw new IllegalArgumentException("no such character: " + id);
    }

    /** The current party copy built from one template; party templates are unique while copies are not. */
    private int characterIdForTemplate(int cid) {
        for (int id : party) {
            if (character(id).cid() == cid) {
                return id;
            }
        }
        throw new IllegalArgumentException("no party character uses template " + cid);
    }

    private PartyPicker.Choice rosterChoice(int cid) {
        for (PartyPicker.Choice choice : PartyPicker.roster()) {
            if (choice.id() == cid) {
                return choice;
            }
        }
        throw new IllegalArgumentException("no such character template: " + cid);
    }

    /** Applies a full non-relic configuration request to one existing copy, validating before changing anything. */
    private static StoredCharacter configured(StoredCharacter current, LoadoutRequest request) {
        int level = request.level() == null ? BattleSession.pickedLevel() : request.level();
        if (level < 1) {
            throw new IllegalArgumentException("a character level must be at least 1");
        }
        Loadouts.levelsOf(request.skillLevels());
        boolean exRank = Boolean.TRUE.equals(request.exRank());
        if (exRank && !ExRanks.exists(current.cid())) {
            throw new IllegalArgumentException("character " + current.cid() + " has no 奇缘星魂 to equip");
        }
        int eidolonRank = request.eidolonRank() == null ? 0 : request.eidolonRank();
        new BattleSession.Loadout(current.cid(), level, null, List.of(), exRank, eidolonRank);
        Map<String, Integer> levels = request.skillLevels() == null ? Map.of()
                : Map.copyOf(request.skillLevels());
        return new StoredCharacter(current.id(), current.cid(), level, request.weapon(), levels, exRank,
                eidolonRank, current.techniqueOn());
    }

    private static StoredCharacter withConfig(StoredCharacter current, int level, WeaponRequest weapon,
                                              Map<String, Integer> levels, boolean exRank, int eidolonRank) {
        return new StoredCharacter(current.id(), current.cid(), level, weapon, levels, exRank, eidolonRank,
                current.techniqueOn());
    }

    private static StoredCharacter withTechniques(StoredCharacter current, boolean on) {
        return new StoredCharacter(current.id(), current.cid(), current.level(), current.weapon(),
                current.skillLevels(), current.exRank(), current.eidolonRank(), on);
    }

    /** Replaces one copy in the roster by id, preserving its position and every field not in the new record. */
    private void setCharacter(StoredCharacter updated) {
        List<StoredCharacter> next = new ArrayList<>(characters);
        next.set(characterIndex(updated.id()), updated);
        characters = List.copyOf(next);
    }

    /** The current party as core loadouts, each built from its own copy and the relics on that exact copy. */
    private List<BattleSession.Loadout> partyLoadouts() {
        List<BattleSession.Loadout> members = new ArrayList<>(party.size());
        for (int id : party) {
            StoredCharacter copy = character(id);
            members.add(Loadouts.of(copy, relicRequestsFor(copy.id()), unboundedRelics));
        }
        return List.copyOf(members);
    }

    private static WeaponRequest wireWeapon(BattleSession.WeaponSpec weapon) {
        return weapon == null ? null : new WeaponRequest(weapon.wid(), weapon.level(), weapon.promoted(),
                weapon.rank());
    }

    /** The relics the library has equipped on one character copy, in library id order. */
    private List<RelicRequest> relicRequestsFor(int characterId) {
        List<RelicRequest> out = new ArrayList<>();
        for (RelicLibraryItemView item : relicLibrary) {
            if (Objects.equals(item.equippedBy(), Integer.valueOf(characterId))) {
                out.add(RelicLibrary.request(item));
            }
        }
        return out;
    }

    /** The ids of the saved relics currently equipped on one character copy, for the character view. */
    private List<Integer> relicIdsFor(int characterId) {
        List<Integer> out = new ArrayList<>();
        for (RelicLibraryItemView item : relicLibrary) {
            if (Objects.equals(item.equippedBy(), Integer.valueOf(characterId))) {
                out.add(item.id());
            }
        }
        return out;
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
            List<StoredCharacter> savedCharacters = saved.characters();
            if (savedCharacters == null) {
                throw new IllegalArgumentException("the saved character roster is missing");
            }
            Set<Integer> savedIds = new LinkedHashSet<>();
            int maxCharacterId = 0;
            for (StoredCharacter copy : savedCharacters) {
                if (copy == null || copy.id() <= 0 || !savedIds.add(copy.id())) {
                    throw new IllegalArgumentException("the saved character roster has an invalid copy or id");
                }
                rosterChoice(copy.cid());
                if (copy.level() < 1) {
                    throw new IllegalArgumentException("a saved character has an invalid level");
                }
                if (copy.skillLevels() == null) {
                    throw new IllegalArgumentException("the saved character skill levels are missing");
                }
                Loadouts.levelsOf(copy.skillLevels());
                if (copy.exRank() && !ExRanks.exists(copy.cid())) {
                    throw new IllegalArgumentException("a saved character equips a missing EX rank");
                }
                new BattleSession.Loadout(copy.cid(), copy.level(), null, List.of(), copy.exRank(),
                        copy.eidolonRank());
                maxCharacterId = Math.max(maxCharacterId, copy.id());
            }
            if (saved.nextCharacterId() <= maxCharacterId) {
                throw new IllegalArgumentException("the saved character id counter is invalid");
            }
            if (saved.partyIds() == null || saved.partyIds().size() > PartyPicker.MAX_MEMBERS) {
                throw new IllegalArgumentException("the saved party size is invalid");
            }
            Set<Integer> partyIds = new LinkedHashSet<>();
            Set<Integer> partyTemplates = new LinkedHashSet<>();
            for (Integer id : saved.partyIds()) {
                if (id == null || !partyIds.add(id) || !savedIds.contains(id)) {
                    throw new IllegalArgumentException("the saved party has an empty, duplicate, or unknown member");
                }
                StoredCharacter copy = savedCharacters.stream()
                        .filter(candidate -> candidate.id() == id).findFirst().orElseThrow();
                if (!partyTemplates.add(copy.cid())) {
                    throw new IllegalArgumentException("the saved party holds two copies of one template");
                }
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
            if (saved.entrant() != null && !partyIds.contains(saved.entrant())) {
                throw new IllegalArgumentException("the saved entrant is not a party member");
            }
            if (saved.relicLibrary() == null) {
                throw new IllegalArgumentException("the saved relic library is missing");
            }
            List<RelicLibraryItemView> savedLibrary = new ArrayList<>();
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
                    if (!savedIds.contains(item.equippedBy())) {
                        throw new IllegalArgumentException("a saved relic is equipped by a character outside "
                                + "the saved roster");
                    }
                    if (!wornSlots.add(item.equippedBy() + "|" + item.slot())) {
                        throw new IllegalArgumentException("two saved relics claim the same worn slot");
                    }
                }
                maxId = Math.max(maxId, item.id());
                savedLibrary.add(item);
            }
            if (saved.nextRelicId() <= maxId) {
                throw new IllegalArgumentException("the saved relic id counter is invalid");
            }

            characters = List.copyOf(savedCharacters);
            party = List.copyOf(saved.partyIds());
            unboundedRelics = saved.unboundedRelics();
            relicLibrary = List.copyOf(savedLibrary);
            // Build every saved copy once now, so an invalid light cone or relic link is refused as a whole.
            for (StoredCharacter copy : savedCharacters) {
                Loadouts.of(copy, relicRequestsFor(copy.id()), unboundedRelics);
            }
            nextRelicId = saved.nextRelicId();
            nextCharacterId = saved.nextCharacterId();
            entrant = saved.entrant();
            entryMethod = savedMethod;
            enemyLevel = saved.enemyLevel();
            stageId = saved.stageId();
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
        return new PersistedBattleState(PersistedBattleState.CURRENT_VERSION, List.copyOf(characters),
                List.copyOf(party), entrant, entryMethod.name(), enemyLevel, stageId, unboundedRelics,
                List.copyOf(relicLibrary), nextRelicId, nextCharacterId);
    }

    /**
     * Keeps the chosen entrance applicable after the party or its technique switches changed. An entrance
     * that is still valid is left alone; otherwise prefer a teammate whose technique is on, falling back to
     * the first party member entering by map basic attack.
     */
    private void settleEntry() {
        List<Integer> ids = party;
        if (ids.isEmpty()) {
            entrant = null;
            return;
        }
        boolean stillApplies = entrant != null && ids.contains(entrant)
                && (entryMethod != EntryMethod.TECHNIQUE || character(entrant).techniqueOn());
        if (stillApplies) {
            return;
        }
        boolean sameEntrant = entrant != null && ids.contains(entrant);
        for (int id : ids) {
            if (character(id).techniqueOn() && !sameEntrant) {
                entrant = id;
                entryMethod = EntryMethod.TECHNIQUE;
                return;
            }
        }
        if (sameEntrant) {
            entryMethod = EntryMethod.MAP_ATTACK;
            return;
        }
        entrant = ids.get(0);
        entryMethod = character(entrant).techniqueOn() ? EntryMethod.TECHNIQUE : EntryMethod.MAP_ATTACK;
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
        return party;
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
        Integer shownEntrant = runningEntry == null ? entrant : characterIdForTemplate(runningEntry.cid());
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
                charactersOf(),
                exRanks(),
                phase, true,
                stageId, s.wave(), s.waveCount(), s.roundLimit(), s.roundsLeft(),
                s.nextTurnIsFree(), s.nextTurnIsExtraTurn(), List.copyOf(relicLibrary), Long.toString(s.seed()));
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
                charactersOf(),
                exRanks(),
                phase, false,
                stageId, 0, 0, null, null, false, false, List.copyOf(relicLibrary), null);
    }

    /** One technique switch per party member, named the way the camps draw it. */
    private List<TechniqueView> techniques() {
        List<TechniqueView> out = new ArrayList<>();
        for (int id : party) {
            StoredCharacter copy = character(id);
            out.add(new TechniqueView(id, copy.cid(), englishName(copy.cid()), Names.of(copy.cid()),
                    copy.techniqueOn(), pathName(copy.cid())));
        }
        return out;
    }

    /** Every created character copy, whether or not it is in the party. */
    private List<CharacterView> charactersOf() {
        List<CharacterView> out = new ArrayList<>(characters.size());
        for (StoredCharacter copy : characters) {
            out.add(characterView(copy));
        }
        return out;
    }

    /** What the current party wears, in party order, using each copy's own id. */
    private List<CharacterView> loadoutsOf() {
        List<CharacterView> out = new ArrayList<>(party.size());
        for (int id : party) {
            out.add(characterView(character(id)));
        }
        return out;
    }

    private CharacterView characterView(StoredCharacter copy) {
        WeaponRequest weapon = copy.weapon();
        String name;
        try {
            name = rosterChoice(copy.cid()).name();
        } catch (IllegalArgumentException unknown) {
            name = "#" + copy.cid();
        }
        return new CharacterView(copy.id(), copy.cid(), copy.level(),
                weapon == null ? null : weapon.id(),
                weapon == null ? null : weapon.level(),
                weapon != null && weapon.promoted(),
                weapon == null ? null : weapon.rank(),
                relicIdsFor(copy.id()), copy.skillLevels(), copy.exRank(), copy.eidolonRank(),
                name, Names.of(copy.cid()), party.contains(copy.id()), copy.techniqueOn(), pathName(copy.cid()));
    }

    private String englishName(int cid) {
        for (PartyPicker.Choice choice : PartyPicker.roster()) {
            if (choice.id() == cid) {
                return choice.name();
            }
        }
        return "#" + cid;
    }

    private static String pathName(int cid) {
        for (PartyPicker.Choice choice : PartyPicker.roster()) {
            if (choice.id() == cid) {
                return choice.path();
            }
        }
        return "";
    }

    /** The EX ranks the current party can equip, with their current switch. */
    private List<ExRankChoiceView> exRanks() {
        List<ExRankChoiceView> out = new ArrayList<>();
        for (int id : party) {
            StoredCharacter copy = character(id);
            ExRanks.ExRank rank = ExRanks.of(copy.cid());
            if (rank != null) {
                out.add(new ExRankChoiceView(id, copy.cid(), englishName(copy.cid()), Names.of(copy.cid()),
                        rank.name().chinese(), rank.desc().chinese(), copy.exRank(), pathName(copy.cid())));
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
        String path = "";
        // A character is drawn by its English name in the camps and in the battle log; its Chinese name is in
        // the data, and an enemy or a summon already carries a Chinese one.
        String nameCn = "";
        if (who instanceof Character hero) {
            element = name(hero.getElement());
            nameCn = Names.of(hero.getCid());
            path = pathName(hero.getCid());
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
                element, toughnessElement, weaknesses, PlainText.stats(who), path);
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
