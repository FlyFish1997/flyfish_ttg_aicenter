package com.flyfish.aicenter.decision;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

/**
 * 决策接口 v2.0（冻结版）的请求与响应结构。
 * 字段口径见 docs/AI中心协议.md §5、§8。
 */
public final class DecisionDtos {

    private DecisionDtos() {
    }

    public record DecisionRequest(
            @NotBlank(message = "protocolVersion 必填") String protocolVersion,
            @NotBlank(message = "requestId 必填") @Size(max = 64, message = "requestId 最长 64") String requestId,
            @NotBlank(message = "campaignId 必填") String campaignId,
            @NotNull(message = "roundNo 必填") @Min(value = 1, message = "roundNo 从 1 起") Integer roundNo,
            @NotNull(message = "stepNo 必填") @Min(value = 1, message = "stepNo 从 1 起") Integer stepNo,
            @NotNull(message = "npc 必填") @Valid Npc npc,
            @NotNull(message = "state 必填") @Valid State state,
            @NotNull(message = "history 必填") @Valid History history,
            @NotEmpty(message = "tools 至少包含 end_turn") @NotNull List<Map<String, Object>> tools,
            @Valid Feedback feedback) {
    }

    public record Npc(
            @NotBlank(message = "npc.campaignCharacterId 必填") String campaignCharacterId,
            @NotBlank(message = "npc.characterId 必填") String characterId,
            @NotBlank(message = "npc.characterName 必填") String characterName,
            @NotBlank(message = "npc.personaId 必填") String personaId) {
    }

    public record Feedback(
            @NotBlank(message = "feedback.rejectedTool 必填") String rejectedTool,
            @NotBlank(message = "feedback.reason 必填")
            @Size(max = 500, message = "feedback.reason 最长 500 字") String reason) {
    }

    public record State(
            @NotBlank(message = "state.name 必填") String name,
            @NotNull(message = "state.level 必填") Integer level,
            String profession,
            Integer professionLevel,
            @NotNull(message = "state.healthPoint 必填") Integer healthPoint,
            @NotNull(message = "state.maxHealthPoint 必填") Integer maxHealthPoint,
            @NotNull(message = "state.spiritPoint 必填") Integer spiritPoint,
            @NotNull(message = "state.maxSpiritPoint 必填") Integer maxSpiritPoint,
            @NotNull(message = "state.staminaPoint 必填") Integer staminaPoint,
            @NotNull(message = "state.professionPoint 必填") Integer professionPoint,
            @NotNull(message = "state.mindPoint 必填") Integer mindPoint,
            @NotNull(message = "state.attributes 必填") @Valid Attributes attributes,
            @NotNull(message = "state.attacked 必填") Boolean attacked,
            @NotNull(message = "state.dialogued 必填") Boolean dialogued,
            @NotNull(message = "state.explored 必填") Boolean explored,
            @NotNull(message = "state.equipment 必填") List<@Valid Equipment> equipment,
            @NotNull(message = "state.items 必填") List<@Valid Item> items,
            @NotNull(message = "state.skills 必填") List<@Valid Skill> skills,
            @NotNull(message = "state.talents 必填") List<@Valid Talent> talents,
            @NotNull(message = "state.buffs 必填") List<@Valid Buff> buffs,
            @NotNull(message = "state.visionCells 必填") List<@Valid VisionCell> visionCells,
            @NotNull(message = "state.visibleCharacters 必填") List<@Valid VisibleCharacter> visibleCharacters) {
    }

    public record Attributes(
            @NotNull(message = "attributes.strength 必填") Integer strength,
            @NotNull(message = "attributes.constitution 必填") Integer constitution,
            @NotNull(message = "attributes.spirit 必填") Integer spirit,
            @NotNull(message = "attributes.agility 必填") Integer agility,
            @NotNull(message = "attributes.charm 必填") Integer charm) {
    }

    public record Equipment(
            @NotBlank(message = "equipment.characterItemId 必填") String characterItemId,
            @NotBlank(message = "equipment.equipSlot 必填") String equipSlot,
            @NotBlank(message = "equipment.equipSlotName 必填") String equipSlotName,
            @NotBlank(message = "equipment.itemType 必填") String itemType,
            @NotBlank(message = "equipment.itemTypeName 必填") String itemTypeName,
            @NotBlank(message = "equipment.name 必填") String name,
            String description) {
    }

    public record Item(
            @NotBlank(message = "item.characterItemId 必填") String characterItemId,
            @NotBlank(message = "item.name 必填") String name,
            @NotNull(message = "item.quantity 必填") Integer quantity,
            String description) {
    }

    public record Skill(
            @NotBlank(message = "skill.skillId 必填") String skillId,
            @NotBlank(message = "skill.name 必填") String name,
            @NotBlank(message = "skill.type 必填") String type,
            @NotBlank(message = "skill.typeName 必填") String typeName,
            String description) {
    }

    /** 本期不发送天赋类型：只有名称与简介。 */
    public record Talent(
            @NotBlank(message = "talent.name 必填") String name,
            String description) {
    }

    public record Buff(
            @NotBlank(message = "buff.name 必填") String name,
            @NotBlank(message = "buff.category 必填") String category,
            @NotBlank(message = "buff.categoryName 必填") String categoryName,
            @NotNull(message = "buff.remainingRounds 必填") Integer remainingRounds,
            String description) {
    }

    public record VisionCell(
            @NotNull(message = "visionCell.row 必填") Integer row,
            @NotNull(message = "visionCell.col 必填") Integer col,
            String terrainCode,
            @NotNull(message = "visionCell.passable 必填") Boolean passable) {
    }

    public record VisibleCharacter(
            @NotBlank(message = "visibleCharacter.campaignCharacterId 必填") String campaignCharacterId,
            @NotBlank(message = "visibleCharacter.name 必填") String name,
            @NotBlank(message = "visibleCharacter.kind 必填") String kind,
            @NotNull(message = "visibleCharacter.row 必填") Integer row,
            @NotNull(message = "visibleCharacter.col 必填") Integer col) {
    }

    public record History(
            @NotNull(message = "history.actions 必填") List<@Valid HistoryEntry> actions,
            @NotNull(message = "history.dialogues 必填") List<@Valid HistoryEntry> dialogues) {
    }

    public record HistoryEntry(
            @NotNull(message = "history[].roundNo 必填") Integer roundNo,
            @NotBlank(message = "history[].text 必填") String text) {
    }

    public record DecisionResult(
            String protocolVersion,
            String requestId,
            String toolName,
            Map<String, Object> arguments) {
    }
}
