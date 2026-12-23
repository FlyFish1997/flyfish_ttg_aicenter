package com.flyfish.aicenter.ruleqa;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 规则问答提示词黄金文本测试：不启动 Spring，不访问数据库。 */
class RuleQaPromptRendererTest {

    private final PromptRenderer renderer = new PromptRenderer();

    @Test
    void rendersGoldenPromptWithBookChunksQuestionAndStrictJsonInstruction() {
        RuleQaDtos.RuleQaRequest request = new RuleQaDtos.RuleQaRequest(
                "1.0",
                "req-golden",
                "角色死亡后，他身上的装备会去哪里？",
                new RuleQaDtos.Book("RB-001", "灰港规则书", "2026版"),
                List.of(
                        new RuleQaDtos.Chunk("chunk-1", "RB-06-01", "第一章", "回合与行动顺序",
                                "第六卷", "战斗与行动", "角色死亡后，其携带的装备掉落在死亡位置。"),
                        new RuleQaDtos.Chunk("chunk-2", "RB-07-02", "第二章", "死亡与遗物",
                                "第七卷", "物品与装备", "死亡不会触发额外掉落。")));

        String expected = String.join("\n", List.of(
                "你是业务规则书问答助手。请严格依据下面提供的规则书与候选片段回答用户问题；不得使用候选片段之外的知识，不得编造规则、数值、条件、答案或章节编号。",
                "",
                "【规则书】",
                "ruleBookId：RB-001",
                "bookName：灰港规则书",
                "edition：2026版",
                "",
                "【候选片段】",
                "[片段 1]",
                "chunkId：chunk-1",
                "ruleChapterId：RB-06-01",
                "卷：第六卷 战斗与行动",
                "章：第一章 回合与行动顺序",
                "正文：",
                "角色死亡后，其携带的装备掉落在死亡位置。",
                "",
                "[片段 2]",
                "chunkId：chunk-2",
                "ruleChapterId：RB-07-02",
                "卷：第七卷 物品与装备",
                "章：第二章 死亡与遗物",
                "正文：",
                "死亡不会触发额外掉落。",
                "",
                "【用户问题】",
                "角色死亡后，他身上的装备会去哪里？",
                "",
                "【输出要求】",
                "只输出一个合法的 JSON 对象，不要输出 Markdown 代码围栏，也不要输出 JSON 之外的任何文字。该对象必须包含且仅包含以下四个字段：",
                "{\"answerable\":true,\"answer\":\"...\",\"citations\":[\"...\"],\"candidateChapterIds\":[\"...\"]}",
                "",
                "判定与填写规则：",
                "1. 只能依据“候选片段”作答。若候选片段不足以回答用户问题，必须将 answerable 设为 false；禁止猜测、补全或编造规则、数值与章节。",
                "2. answerable 必须为布尔值 true 或 false。",
                "3. answerable=true 时：answer 必须为非空字符串（不超过 8000 字符），只能陈述候选片段中有依据的内容；citations 必须为非空字符串数组，元素只能取自本次候选片段的 ruleChapterId，且不得重复；candidateChapterIds 必须为空数组 []。",
                "4. answerable=false 时：answer 必须为空字符串 \"\"，citations 必须为空数组 []；candidateChapterIds 必须为字符串数组，元素只能取自本次候选片段的 ruleChapterId，且不得重复；没有相关候选章节时返回空数组 []。",
                "5. citations 和 candidateChapterIds 中的每个元素都必须原样使用本次候选片段中出现过的 ruleChapterId，禁止编造章节 ID 或使用规则书之外的编号。"));

        assertThat(renderer.render(request)).isEqualTo(expected);
    }
}
