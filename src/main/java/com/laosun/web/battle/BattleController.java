package com.laosun.web.battle;

import com.laosun.core.PartyPicker;
import com.laosun.web.battle.Views.AdvanceRequest;
import com.laosun.web.battle.Views.LoadoutRequest;
import com.laosun.web.battle.Views.MemberRequest;
import com.laosun.web.battle.Views.OrderRequest;
import com.laosun.web.battle.Views.PreviewView;
import com.laosun.web.battle.Views.ResetRequest;
import com.laosun.web.battle.Views.SettingsRequest;
import com.laosun.web.battle.Views.SkillBookView;
import com.laosun.web.battle.Views.SkillLevelsRequest;
import com.laosun.web.battle.Views.EquipmentView;
import com.laosun.web.battle.Views.Snapshot;
import com.laosun.web.battle.Views.TechniqueRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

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
    public List<PartyPicker.Choice> roster() {
        return PartyPicker.roster();
    }

    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events() {
        return runtime.stream();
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
        return runtime.technique(body.cid());
    }

    @PostMapping("/filter")
    public Snapshot filter() {
        return runtime.filter();
    }

    @PostMapping("/settings")
    public Snapshot settings(@RequestBody(required = false) SettingsRequest body) {
        return runtime.settings(body == null ? null : body.enemyLevel());
    }

    @PostMapping("/reset")
    public Snapshot reset(@RequestBody(required = false) ResetRequest body) {
        return runtime.reset(body == null ? null : body.ids(), body == null ? null : body.techniques(),
                body == null ? null : body.loadouts());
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
