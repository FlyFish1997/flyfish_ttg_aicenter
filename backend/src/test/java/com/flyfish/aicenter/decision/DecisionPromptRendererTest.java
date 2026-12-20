package com.flyfish.aicenter.decision;

import com.flyfish.aicenter.persona.PersonaEntity;
import com.flyfish.aicenter.worldview.WorldviewEntity;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 提示词渲染的黄金文本测试：不启动 Spring，不访问数据库。 */
class DecisionPromptRendererTest {

    private final DecisionPromptRenderer renderer = new DecisionPromptRenderer();

    @Test
    void rendersFullGoldenPromptInProtocolOrder() {
        DecisionDtos.DecisionRequest request = fullRequest(null);
        String prompt = renderer.render(request, persona("守门人沉默寡言"), worldview("灰港", "灰港是一座雾中的港口"),
                List.of("move", "attack", "use_item", "use_skill", "dialogue", "explore", "give_item", "end_turn"));

        String expected = "你的名字是守门人，所处的世界是：灰港\n灰港是一座雾中的港口，你是这样一个人：守门人沉默寡言。"
                + "在最近你经历了这样一些事情：第12回合，守门人对旅人说话。你和这些人发生过对话：第12回合，守门人对旅人说“城门在日落之后不开”。"
                + "当前所处回合是：12。"
                + "你当前的状态是：等级5，职业战士，职业等级2；生命值12/12，精神值5/5，体力点8，职业点3，心灵点4；"
                + "力量8，体质7，精神4，敏捷6，魅力5；本回合已攻击：否，已对话：是，已探索：否。"
                + "你身上的装备有：右手·武器：长剑（一把常用的长剑）。"
                + "你拥有这些物品：治疗药水×2：恢复少量生命值。"
                + "你拥有这些技能：重击（主动）：一次强力的攻击。"
                + "你有这些天赋：警觉：不容易被偷袭。"
                + "你身上存在一些增减益：戒备（增益，剩余 2 回合）：防御略微提升。"
                + "在你的视野里能看到：(4,7) FLOOR，可通行；(4,8) WALL，不可通行、旅人（PLAYER）位于 (5,8)。"
                + "你能够做的操作有：移动、攻击、使用物品、使用技能、对话、探索、赠予物品、结束回合。"
                + "如你没有想做的事情，应选择结束回合。";
        assertThat(prompt).isEqualTo(expected);
    }

    @Test
    void rendersEmptyCollectionsAndMissingTextsAsNoneWithOnlyEndTurn() {
        DecisionDtos.State state = new DecisionDtos.State(
                "守门人", 1, null, null, 0, 0, 0, 0, 0, 0, 0,
                new DecisionDtos.Attributes(0, 0, 0, 0, 0), false, false, false,
                List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of());
        DecisionDtos.DecisionRequest request = new DecisionDtos.DecisionRequest(
                "2.0", "req-empty", "camp-1", 1, 1,
                new DecisionDtos.Npc("cc-1", "char-1", "守门人", "persona-1"),
                state, new DecisionDtos.History(List.of(), List.of()), List.of(), null);

        String prompt = renderer.render(request, persona(null), worldview("空界", null), List.of("end_turn"));

        assertThat(prompt).contains("所处的世界是：空界，你是这样一个人：无。");
        assertThat(prompt).contains("在最近你经历了这样一些事情：无。你和这些人发生过对话：无。");
        assertThat(prompt).contains("你当前的状态是：等级1，职业无，职业等级无；生命值0/0，精神值0/0，体力点0，职业点0，心灵点0；"
                + "力量0，体质0，精神0，敏捷0，魅力0；本回合已攻击：否，已对话：否，已探索：否。");
        assertThat(prompt).contains("你身上的装备有：无。你拥有这些物品：无。你拥有这些技能：无。你有这些天赋：无。"
                + "你身上存在一些增减益：无。在你的视野里能看到：无、无。");
        assertThat(prompt).endsWith("你能够做的操作有：结束回合。如你没有想做的事情，应选择结束回合。");
    }

    @Test
    void omitsBlankDescriptionsInListsAndKeepsBlankEquipmentDescriptionOutOfParentheses() {
        DecisionDtos.State state = new DecisionDtos.State(
                "守门人", 2, "战士", 1, 5, 5, 3, 3, 4, 1, 2,
                new DecisionDtos.Attributes(1, 2, 3, 4, 5), true, false, true,
                List.of(new DecisionDtos.Equipment("ci-1", "LEFT_HAND", "左手", "WEAPON", "武器", "短刀", "  ")),
                List.of(new DecisionDtos.Item("ci-2", "绷带", 1, "")),
                List.of(new DecisionDtos.Skill("sk-1", "格挡", "PASSIVE", "被动", null)),
                List.of(new DecisionDtos.Talent("夜视", null)),
                List.of(new DecisionDtos.Buff("流血", "DEBUFF", "减益", 1, null)),
                List.of(new DecisionDtos.VisionCell(1, 1, null, true)),
                List.of());
        DecisionDtos.DecisionRequest request = new DecisionDtos.DecisionRequest(
                "2.0", "req-1", "camp-1", 2, 1,
                new DecisionDtos.Npc("cc-1", "char-1", "守门人", "persona-1"),
                state, new DecisionDtos.History(List.of(), List.of()), List.of(), null);

        String prompt = renderer.render(request, persona(""), worldview("", ""), List.of("end_turn"));

        assertThat(prompt).contains("所处的世界是：无，你是这样一个人：无。");
        assertThat(prompt).contains("你身上的装备有：左手·武器：短刀。");
        assertThat(prompt).contains("你拥有这些物品：绷带×1。你拥有这些技能：格挡（被动）。你有这些天赋：夜视。");
        assertThat(prompt).contains("你身上存在一些增减益：流血（减益，剩余 1 回合）。");
        assertThat(prompt).contains("在你的视野里能看到：(1,1) 无，可通行、无。");
    }

    @Test
    void appendsFeedbackParagraphOnlyWhenFeedbackPresent() {
        DecisionDtos.Feedback known = new DecisionDtos.Feedback("use_skill", "技能冷却中");
        String withFeedback = renderer.render(fullRequest(known), persona("守门人"), worldview("灰港", "雾港"), List.of("end_turn"));
        assertThat(withFeedback).endsWith("\n\n你刚才选择的操作（使用技能）无法执行，原因是：技能冷却中。"
                + "请重新选择一项你能够做的操作，并只通过工具调用回答。");
        assertThat(withFeedback).contains("你能够做的操作有：结束回合。如你没有想做的事情，应选择结束回合。\n\n你刚才选择的操作");

        DecisionDtos.Feedback unknown = new DecisionDtos.Feedback("teleport", "不允许的传送");
        String unknownFeedback = renderer.render(fullRequest(unknown), persona("守门人"), worldview("灰港", "雾港"), List.of("end_turn"));
        assertThat(unknownFeedback).endsWith("\n\n你刚才选择的操作（teleport）无法执行，原因是：不允许的传送。"
                + "请重新选择一项你能够做的操作，并只通过工具调用回答。");

        String withoutFeedback = renderer.render(fullRequest(null), persona("守门人"), worldview("灰港", "雾港"), List.of("end_turn"));
        assertThat(withoutFeedback).endsWith("如你没有想做的事情，应选择结束回合。");
    }

    private static DecisionDtos.DecisionRequest fullRequest(DecisionDtos.Feedback feedback) {
        DecisionDtos.State state = new DecisionDtos.State(
                "守门人", 5, "战士", 2, 12, 12, 5, 5, 8, 3, 4,
                new DecisionDtos.Attributes(8, 7, 4, 6, 5), false, true, false,
                List.of(new DecisionDtos.Equipment("ci-weapon-01", "RIGHT_HAND", "右手", "WEAPON", "武器", "长剑", "一把常用的长剑")),
                List.of(new DecisionDtos.Item("ci-potion-01", "治疗药水", 2, "恢复少量生命值")),
                List.of(new DecisionDtos.Skill("sk01", "重击", "ACTIVE", "主动", "一次强力的攻击")),
                List.of(new DecisionDtos.Talent("警觉", "不容易被偷袭")),
                List.of(new DecisionDtos.Buff("戒备", "BUFF", "增益", 2, "防御略微提升")),
                List.of(new DecisionDtos.VisionCell(4, 7, "FLOOR", true), new DecisionDtos.VisionCell(4, 8, "WALL", false)),
                List.of(new DecisionDtos.VisibleCharacter("cc02", "旅人", "PLAYER", 5, 8)));
        DecisionDtos.History history = new DecisionDtos.History(
                List.of(new DecisionDtos.HistoryEntry(12, "第12回合，守门人对旅人说话")),
                List.of(new DecisionDtos.HistoryEntry(12, "第12回合，守门人对旅人说“城门在日落之后不开”")));
        return new DecisionDtos.DecisionRequest("2.0", "req-golden", "camp-1", 12, 2,
                new DecisionDtos.Npc("cc-01", "char-01", "守门人", "persona-01"),
                state, history, new ArrayList<>(), feedback);
    }

    private static PersonaEntity persona(String description) {
        PersonaEntity p = new PersonaEntity();
        p.setPersonaId("persona-01");
        p.setName("守门人");
        p.setDescription(description);
        p.setEnabled(true);
        return p;
    }

    private static WorldviewEntity worldview(String name, String content) {
        WorldviewEntity w = new WorldviewEntity();
        w.setWorldviewId("world-01");
        w.setName(name);
        w.setContent(content);
        return w;
    }
}
