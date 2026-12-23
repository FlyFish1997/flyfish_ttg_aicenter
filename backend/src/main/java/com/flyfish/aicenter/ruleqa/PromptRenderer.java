package com.flyfish.aicenter.ruleqa;

import org.springframework.stereotype.Component;

/**
 * 按 docs/规则问答协议.md §4 渲染规则问答提示词。
 * 只做文本拼装；不读数据库、不调用模型、不保存提示词。
 */
@Component
public class PromptRenderer {

    public String render(RuleQaDtos.RuleQaRequest request) {
        RuleQaDtos.Book book = request.book();
        StringBuilder prompt = new StringBuilder();
        prompt.append("你是业务规则书问答助手。请严格依据下面提供的规则书与候选片段回答用户问题；")
                .append("不得使用候选片段之外的知识，不得编造规则、数值、条件、答案或章节编号。\n\n");
        prompt.append("【规则书】\n");
        prompt.append("ruleBookId：").append(book.ruleBookId()).append('\n');
        prompt.append("bookName：").append(book.bookName()).append('\n');
        prompt.append("edition：").append(book.edition() == null ? "" : book.edition()).append('\n');
        prompt.append("\n【候选片段】\n");
        int index = 1;
        for (RuleQaDtos.Chunk chunk : request.chunks()) {
            prompt.append("[片段 ").append(index++).append("]\n");
            prompt.append("chunkId：").append(chunk.chunkId()).append('\n');
            prompt.append("ruleChapterId：").append(chunk.ruleChapterId()).append('\n');
            prompt.append("卷：").append(chunk.volumeNo()).append(" ").append(chunk.volumeTitle()).append('\n');
            prompt.append("章：").append(chunk.chapterNo()).append(" ").append(chunk.chapterTitle()).append('\n');
            prompt.append("正文：\n").append(chunk.text()).append("\n\n");
        }
        prompt.append("【用户问题】\n");
        prompt.append(request.question()).append("\n\n");
        prompt.append("【输出要求】\n");
        prompt.append("只输出一个合法的 JSON 对象，不要输出 Markdown 代码围栏，也不要输出 JSON 之外的任何文字。")
                .append("该对象必须包含且仅包含以下四个字段：\n");
        prompt.append("{\"answerable\":true,\"answer\":\"...\",\"citations\":[\"...\"],\"candidateChapterIds\":[\"...\"]}\n\n");
        prompt.append("判定与填写规则：\n");
        prompt.append("1. 只能依据“候选片段”作答。若候选片段不足以回答用户问题，必须将 answerable 设为 false；")
                .append("禁止猜测、补全或编造规则、数值与章节。\n");
        prompt.append("2. answerable 必须为布尔值 true 或 false。\n");
        prompt.append("3. answerable=true 时：answer 必须为非空字符串（不超过 8000 字符），")
                .append("只能陈述候选片段中有依据的内容；citations 必须为非空字符串数组，")
                .append("元素只能取自本次候选片段的 ruleChapterId，且不得重复；candidateChapterIds 必须为空数组 []。\n");
        prompt.append("4. answerable=false 时：answer 必须为空字符串 \"\"，citations 必须为空数组 []；")
                .append("candidateChapterIds 必须为字符串数组，元素只能取自本次候选片段的 ruleChapterId，")
                .append("且不得重复；没有相关候选章节时返回空数组 []。\n");
        prompt.append("5. citations 和 candidateChapterIds 中的每个元素都必须原样使用本次候选片段中出现过的 ruleChapterId，")
                .append("禁止编造章节 ID 或使用规则书之外的编号。");
        return prompt.toString();
    }
}
