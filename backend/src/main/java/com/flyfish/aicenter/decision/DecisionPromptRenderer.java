package com.flyfish.aicenter.decision;

import com.flyfish.aicenter.persona.PersonaEntity;
import com.flyfish.aicenter.worldview.WorldviewEntity;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 按 docs/AI中心协议.md §7 的固定模板渲染决策提示词。
 * 只做文本拼装；不读数据库、不调用模型、不保存提示词。
 */
@Component
public class DecisionPromptRenderer {

    /** 工具名到中文操作名的固定顺序（协议 §7.2）。 */
    private static final Map<String, String> TOOL_LABELS;

    static {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("move", "移动");
        labels.put("attack", "攻击");
        labels.put("use_item", "使用物品");
        labels.put("use_skill", "使用技能");
        labels.put("dialogue", "对话");
        labels.put("explore", "探索");
        labels.put("give_item", "赠予物品");
        labels.put("end_turn", "结束回合");
        TOOL_LABELS = Collections.unmodifiableMap(labels);
    }

    public String render(DecisionDtos.DecisionRequest request, PersonaEntity persona, WorldviewEntity worldview,
                         List<String> toolNames) {
        DecisionDtos.State state = request.state();
        DecisionDtos.History history = request.history();

        StringBuilder prompt = new StringBuilder();
        prompt.append("你的名字是").append(state.name());
        prompt.append("，所处的世界是：").append(worldviewText(worldview));
        prompt.append("，你是这样一个人：").append(orNone(persona.getDescription()));
        prompt.append("。在最近你经历了这样一些事情：").append(actionHistory(history));
        prompt.append("。你和这些人发生过对话：").append(dialogueHistory(history));
        prompt.append("。当前所处回合是：").append(request.roundNo());
        prompt.append("。你当前的状态是：").append(roleState(state));
        prompt.append("。你身上的装备有：").append(equipment(state));
        prompt.append("。你拥有这些物品：").append(items(state));
        prompt.append("。你拥有这些技能：").append(skills(state));
        prompt.append("。你有这些天赋：").append(talents(state));
        prompt.append("。你身上存在一些增减益：").append(buffs(state));
        prompt.append("。在你的视野里能看到：").append(visionCells(state)).append("、").append(visibleCharacters(state));
        prompt.append("。你能够做的操作有：").append(availableOperations(toolNames));
        prompt.append("。如你没有想做的事情，应选择结束回合。");

        DecisionDtos.Feedback feedback = request.feedback();
        if (feedback != null) {
            String rejectedLabel = TOOL_LABELS.getOrDefault(feedback.rejectedTool(), feedback.rejectedTool());
            prompt.append("\n\n你刚才选择的操作（").append(rejectedLabel)
                    .append("）无法执行，原因是：").append(feedback.reason())
                    .append("。请重新选择一项你能够做的操作，并只通过工具调用回答。");
        }
        return prompt.toString();
    }

    private static String worldviewText(WorldviewEntity worldview) {
        String name = trimToEmpty(worldview.getName());
        String content = trimToEmpty(worldview.getContent());
        if (name.isEmpty() && content.isEmpty()) {
            return "无";
        }
        if (content.isEmpty()) {
            return name;
        }
        return name.isEmpty() ? content : name + "\n" + content;
    }

    private static String actionHistory(DecisionDtos.History history) {
        return joinedLines(history.actions(), "无");
    }

    private static String dialogueHistory(DecisionDtos.History history) {
        return joinedLines(history.dialogues(), "无");
    }

    private static String joinedLines(List<DecisionDtos.HistoryEntry> entries, String emptyText) {
        if (entries == null || entries.isEmpty()) {
            return emptyText;
        }
        List<String> lines = new ArrayList<>();
        for (DecisionDtos.HistoryEntry entry : entries) {
            lines.add(entry.text());
        }
        return String.join("\n", lines);
    }

    private static String roleState(DecisionDtos.State s) {
        DecisionDtos.Attributes a = s.attributes();
        return "等级" + s.level()
                + "，职业" + orNone(s.profession())
                + "，职业等级" + (s.professionLevel() == null ? "无" : s.professionLevel())
                + "；生命值" + s.healthPoint() + "/" + s.maxHealthPoint()
                + "，精神值" + s.spiritPoint() + "/" + s.maxSpiritPoint()
                + "，体力点" + s.staminaPoint()
                + "，职业点" + s.professionPoint()
                + "，心灵点" + s.mindPoint()
                + "；力量" + a.strength()
                + "，体质" + a.constitution()
                + "，精神" + a.spirit()
                + "，敏捷" + a.agility()
                + "，魅力" + a.charm()
                + "；本回合已攻击：" + yesNo(s.attacked())
                + "，已对话：" + yesNo(s.dialogued())
                + "，已探索：" + yesNo(s.explored());
    }

    private static String equipment(DecisionDtos.State s) {
        if (s.equipment() == null || s.equipment().isEmpty()) {
            return "无";
        }
        List<String> parts = new ArrayList<>();
        for (DecisionDtos.Equipment e : s.equipment()) {
            StringBuilder one = new StringBuilder();
            one.append(e.equipSlotName()).append("·").append(e.itemTypeName()).append("：").append(e.name());
            if (!isBlank(e.description())) {
                one.append("（").append(e.description()).append("）");
            }
            parts.add(one.toString());
        }
        return String.join("；", parts);
    }

    private static String items(DecisionDtos.State s) {
        if (s.items() == null || s.items().isEmpty()) {
            return "无";
        }
        List<String> parts = new ArrayList<>();
        for (DecisionDtos.Item item : s.items()) {
            parts.add(withDescription(item.name() + "×" + item.quantity(), item.description()));
        }
        return String.join("；", parts);
    }

    private static String skills(DecisionDtos.State s) {
        if (s.skills() == null || s.skills().isEmpty()) {
            return "无";
        }
        List<String> parts = new ArrayList<>();
        for (DecisionDtos.Skill skill : s.skills()) {
            parts.add(withDescription(skill.name() + "（" + skill.typeName() + "）", skill.description()));
        }
        return String.join("；", parts);
    }

    private static String talents(DecisionDtos.State s) {
        if (s.talents() == null || s.talents().isEmpty()) {
            return "无";
        }
        List<String> parts = new ArrayList<>();
        for (DecisionDtos.Talent talent : s.talents()) {
            parts.add(withDescription(talent.name(), talent.description()));
        }
        return String.join("；", parts);
    }

    private static String buffs(DecisionDtos.State s) {
        if (s.buffs() == null || s.buffs().isEmpty()) {
            return "无";
        }
        List<String> parts = new ArrayList<>();
        for (DecisionDtos.Buff buff : s.buffs()) {
            String base = buff.name() + "（" + buff.categoryName() + "，剩余 " + buff.remainingRounds() + " 回合）";
            parts.add(withDescription(base, buff.description()));
        }
        return String.join("；", parts);
    }

    private static String visionCells(DecisionDtos.State s) {
        if (s.visionCells() == null || s.visionCells().isEmpty()) {
            return "无";
        }
        List<String> parts = new ArrayList<>();
        for (DecisionDtos.VisionCell cell : s.visionCells()) {
            parts.add("(" + cell.row() + "," + cell.col() + ") " + orNone(cell.terrainCode())
                    + "，" + (Boolean.TRUE.equals(cell.passable()) ? "可通行" : "不可通行"));
        }
        return String.join("；", parts);
    }

    private static String visibleCharacters(DecisionDtos.State s) {
        if (s.visibleCharacters() == null || s.visibleCharacters().isEmpty()) {
            return "无";
        }
        List<String> parts = new ArrayList<>();
        for (DecisionDtos.VisibleCharacter c : s.visibleCharacters()) {
            parts.add(c.name() + "（" + c.kind() + "）位于 (" + c.row() + "," + c.col() + ")");
        }
        return String.join("；", parts);
    }

    private static String availableOperations(List<String> toolNames) {
        Set<String> present = new LinkedHashSet<>(toolNames == null ? List.of() : toolNames);
        List<String> operations = new ArrayList<>();
        for (Map.Entry<String, String> entry : TOOL_LABELS.entrySet()) {
            if (present.contains(entry.getKey())) {
                operations.add(entry.getValue());
            }
        }
        return operations.isEmpty() ? "无" : String.join("、", operations);
    }

    private static String withDescription(String base, String description) {
        return isBlank(description) ? base : base + "：" + description;
    }

    private static String orNone(String value) {
        return isBlank(value) ? "无" : value;
    }

    private static String yesNo(Boolean value) {
        return Boolean.TRUE.equals(value) ? "是" : "否";
    }

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
