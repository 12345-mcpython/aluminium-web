package com.laosun.web.battle;

import com.laosun.core.PartyPicker;
import com.laosun.web.battle.Views.AdvanceRequest;
import com.laosun.web.battle.Views.CharacterView;
import com.laosun.web.battle.Views.CreateCharacterRequest;
import com.laosun.web.battle.Views.EntryRequest;
import com.laosun.web.battle.Views.EndgameView;
import com.laosun.web.battle.Views.EquipRelicRequest;
import com.laosun.web.battle.Views.EidolonRequest;
import com.laosun.web.battle.Views.ExRankRequest;
import com.laosun.web.battle.Views.LoadoutRequest;
import com.laosun.web.battle.Views.MemberRequest;
import com.laosun.web.battle.Views.LevelsRequest;
import com.laosun.web.battle.Views.OrderRequest;
import com.laosun.web.battle.Views.PartyRequest;
import com.laosun.web.battle.Views.PreviewView;
import com.laosun.web.battle.Views.RelicFilterRequest;
import com.laosun.web.battle.Views.RelicLibraryItemView;
import com.laosun.web.battle.Views.RelicPreview;
import com.laosun.web.battle.Views.RelicPreviewsRequest;
import com.laosun.web.battle.Views.RelicRequest;
import com.laosun.web.battle.Views.RosterView;
import com.laosun.web.battle.Views.SettingsRequest;
import com.laosun.web.battle.Views.StageRequest;
import com.laosun.web.battle.Views.SkillBookView;
import com.laosun.web.battle.Views.SkillLevelsRequest;
import com.laosun.web.battle.Views.EquipmentView;
import com.laosun.web.battle.Views.Snapshot;
import com.laosun.web.battle.Views.TechniqueRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

/**
 * The whole HTTP surface: a page reads the screen, posts an intent, and gets the new screen back.
 */
@RestController
@RequestMapping("/api")
public class BattleController {

    private final BattleRuntime runtime;

    public BattleController(BattleRuntime runtime) {
        this.runtime = runtime;
    }

    @GetMapping("/state")
    public Snapshot state() {
        return runtime.state();
    }

    @GetMapping("/equipment")
    public EquipmentView equipment() {
        return EquipmentCatalog.build();
    }

    /**
     * The endgame modes, their seasons, entries, nodes and Starward variants.
     *
     * @return the catalog
     */
    @GetMapping("/endgame")
    public EndgameView endgame() {
        return EndgameCatalog.view();
    }

    /**
     * What one member's equipment comes to, built by the engine and without touching the fight on screen.
     *
     * @param body who it is and what it wears
     * @return the preview
     */
    @PostMapping("/equipment/preview")
    public PreviewView preview(@RequestBody LoadoutRequest body) {
        return runtime.preview(body);
    }

    /**
     * One character's whole kit, read from the engine's own skill table.
     *
     * @param cid the character
     * @return the kit
     */
    @GetMapping("/skills/{cid}")
    public SkillBookView skills(@PathVariable int cid) {
        return runtime.skills(cid, null);
    }

    /**
     * The same kit at stated skill levels, so a screen can show what a level does before a battle is started.
     *
     * @param body the character and the levels it should be read at
     * @return the kit
     */
    @PostMapping("/skills/preview")
    public SkillBookView skillsPreview(@RequestBody SkillLevelsRequest body) {
        return runtime.skills(body.cid(), body.skillLevels());
    }

    @GetMapping("/roster")
    public List<RosterView> roster() {
        return PartyPicker.roster().stream()
                .map(choice -> new RosterView(choice.id(), choice.name(), Names.of(choice.id()),
                        choice.element(), choice.rarity(), choice.path()))
                .toList();
    }

    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events() {
        return runtime.stream();
    }

    /**
     * Opens a battle. Nothing is built until it is started.
     *
     * @return the screen afterwards
     */
    @PostMapping("/open")
    public Snapshot open() {
        return runtime.open();
    }

    /**
     * Starts the open battle, which is where the engine builds it.
     *
     * @param requested a decimal signed 64-bit battle seed, or absent for a fresh random long
     * @return the screen afterwards
     */
    @PostMapping("/start")
    public Snapshot start(@RequestParam(name = "seed", required = false) String requested) {
        Long seed = null;
        if (requested != null && !requested.isBlank()) {
            try {
                seed = Long.valueOf(requested.trim());
            } catch (NumberFormatException invalid) {
                throw new IllegalArgumentException("the battle seed must be a signed 64-bit integer");
            }
        }
        return runtime.start(seed);
    }

    /**
     * Destroys the battle on screen, started or not; the party and the settings stay for the next one.
     *
     * @return the screen afterwards
     */
    @PostMapping("/close")
    public Snapshot close() {
        return runtime.close();
    }

    @PostMapping("/order")
    public Snapshot order(@RequestBody OrderRequest body) {
        return runtime.order(body.slot(), body.target());
    }

    @PostMapping("/forget")
    public Snapshot forget() {
        return runtime.forget();
    }

    @PostMapping("/advance")
    public Snapshot advance(@RequestBody(required = false) AdvanceRequest body) {
        return runtime.advance(body != null && Boolean.TRUE.equals(body.auto()));
    }

    @PostMapping("/ultra")
    public Snapshot ultra(@RequestBody MemberRequest body) {
        return runtime.ultra(body.member());
    }

    @PostMapping("/technique")
    public Snapshot technique(@RequestBody TechniqueRequest body) {
        return runtime.technique(body.characterId());
    }

    @PostMapping("/ex-rank")
    public Snapshot exRank(@RequestBody ExRankRequest body) {
        return runtime.exRank(body.characterId(), body.on());
    }

    /**
     * Sets one party member's ordinary Eidolon rank for the next battle.
     *
     * @param body the character and its rank (0-6)
     * @return the screen afterwards
     */
    @PostMapping("/eidolon")
    public Snapshot eidolon(@RequestBody EidolonRequest body) {
        return runtime.eidolon(body.characterId(), body.rank());
    }

    @PostMapping("/entrant")
    public Snapshot entrant(@RequestBody EntryRequest body) {
        if (body.characterId() == null) {
            throw new IllegalArgumentException("an entrant needs a party character id");
        }
        return runtime.entrant(body.characterId(), body.method());
    }

    @PostMapping("/filter")
    public Snapshot filter() {
        return runtime.filter();
    }

    @PostMapping("/settings")
    public Snapshot settings(@RequestBody(required = false) SettingsRequest body) {
        return runtime.settings(body == null ? null : body.enemyLevel(),
                body == null ? null : body.unboundedRelics());
    }

    /**
     * Chooses the endgame stage the next battle is built from; a null id returns to the demo battle.
     *
     * @param body the stage id
     * @return the screen afterwards
     */
    @PostMapping("/stage")
    public Snapshot stage(@RequestBody(required = false) StageRequest body) {
        return runtime.stage(body == null ? null : body.stageId());
    }

    /**
     * Names the party the next battle is built with.
     *
     * @param body the party and whose technique is declared
     * @return the screen afterwards
     */
    @PostMapping("/party")
    public Snapshot party(@RequestBody PartyRequest body) {
        return runtime.party(body.ids(), body.techniques());
    }

    /** Lists every created character; the same list is also in every snapshot as {@code characters}. */
    @GetMapping("/characters")
    public List<CharacterView> characters() {
        return runtime.characters();
    }

    /** Creates one more independent copy of a game-data character; repeated templates are allowed. */
    @PostMapping("/characters")
    public Snapshot createCharacter(@RequestBody CreateCharacterRequest body) {
        return runtime.createCharacter(body);
    }

    /** Deletes one created character, returning its equipped relics to the library and removing it from the party. */
    @DeleteMapping("/characters/{id}")
    public Snapshot deleteCharacter(@PathVariable int id) {
        return runtime.deleteCharacter(id);
    }

    /**
     * Updates the non-relic configuration of created characters by their own ids. Party membership does not
     * change, and characters left out keep their configuration. Relics are equipped only through their library.
     *
     * @param body one created character per entry
     * @return the screen afterwards
     */
    @PostMapping("/loadouts")
    public Snapshot loadouts(@RequestBody List<LoadoutRequest> body) {
        return runtime.loadouts(body);
    }

    /** Lists the saved relic library; the same list is also part of every snapshot. */
    @GetMapping("/relics")
    public List<RelicLibraryItemView> relics() {
        return runtime.relics();
    }

    /**
     * Reads only the saved relics matching every active criterion. A criterion's values are alternatives;
     * criteria with values all intersect.
     *
     * @param body the combined filter; an empty body or empty values means no restriction
     * @return the matching pieces in library order
     */
    @PostMapping("/relics/filter")
    public List<RelicLibraryItemView> filterRelics(@RequestBody(required = false) RelicFilterRequest body) {
        return runtime.filterRelics(body);
    }

    /** Saves one concrete relic piece in the library. */
    @PostMapping("/relics")
    public Snapshot addRelic(@RequestBody RelicRequest body) {
        return runtime.addRelic(body);
    }

    /** Updates one saved relic's stats; its slot cannot change. */
    @PutMapping("/relics/{id}")
    public Snapshot updateRelic(@PathVariable int id, @RequestBody RelicRequest body) {
        return runtime.updateRelic(id, body);
    }

    /** Removes one saved relic that is not equipped. */
    @DeleteMapping("/relics/{id}")
    public Snapshot deleteRelic(@PathVariable int id) {
        return runtime.deleteRelic(id);
    }

    /**
     * Imports every relic from a reliquary-archiver export. The body is the archive JSON itself (or its bare
     * {@code relics} array); the query parameter chooses whether existing pieces are overwritten or kept.
     *
     * @param mode    {@code overwrite} or {@code append}
     * @param archive the parsed reliquary-archiver export
     * @return the screen afterwards
     */
    @PostMapping("/relics/import")
    public Snapshot importRelics(@RequestParam(name = "mode") String mode, @RequestBody JsonNode archive) {
        return runtime.importRelics(ReliquaryArchive.relics(archive), mode);
    }

    /**
     * Imports the archive's characters as independent copies, with their light cones, skills, Eidolons, EX
     * ranks and the relics worn by each. {@code overwrite} replaces the roster and library; {@code append}
     * adds every copy beside the existing ones.
     *
     * @param mode    {@code overwrite} or {@code append}
     * @param archive the parsed reliquary-archiver export
     * @return the screen afterwards
     */
    @PostMapping("/archive/import")
    public Snapshot importArchive(@RequestParam(name = "mode") String mode, @RequestBody JsonNode archive) {
        return runtime.importAccount(ReliquaryArchive.account(archive), mode);
    }

    /** Builds one saved relic with the engine, even while it is unequipped or worn by another member. */
    @GetMapping("/relics/{id}/preview")
    public RelicPreview relicPreview(@PathVariable int id) {
        return runtime.relicPreview(id);
    }

    /**
     * Builds every requested saved relic with the engine in one read-only call.
     *
     * @param body the saved relic ids, in the order the page wants the map entries
     * @return id to engine preview; duplicate ids occur once
     */
    @PostMapping("/relics/preview")
    public Map<Integer, RelicPreview> relicPreviews(@RequestBody RelicPreviewsRequest body) {
        if (body == null) {
            throw new IllegalArgumentException("a list of relic ids is required");
        }
        return runtime.relicPreviews(body.ids());
    }

    /** Equips one saved relic on one created character for the next battle. */
    @PostMapping("/relics/{id}/equip")
    public Snapshot equipRelic(@PathVariable int id, @RequestBody EquipRelicRequest body) {
        return runtime.equipRelic(id, body.characterId());
    }

    /** Unequips one saved relic while keeping it in the library. */
    @PostMapping("/relics/{id}/unequip")
    public Snapshot unequipRelic(@PathVariable int id) {
        return runtime.unequipRelic(id);
    }

    /**
     * Names the skill levels the next battle is built at.
     *
     * @param body created character id to slot to level
     * @return the screen afterwards
     */
    @PostMapping("/levels")
    public Snapshot levels(@RequestBody LevelsRequest body) {
        return runtime.levels(body.levels());
    }

    /**
     * A refused command is an answer, not a fault: the engine's own reason goes back as it was said.
     *
     * @param refused what went wrong
     * @return the message
     */
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> refused(IllegalArgumentException refused) {
        return Map.of("error", refused.getMessage() == null ? "refused" : refused.getMessage());
    }
}
