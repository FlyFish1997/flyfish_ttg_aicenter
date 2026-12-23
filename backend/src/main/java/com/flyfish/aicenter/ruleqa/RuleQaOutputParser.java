package com.flyfish.aicenter.ruleqa;

import com.flyfish.aicenter.common.BizException;
import com.flyfish.aicenter.common.ErrorCode;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 解析并校验规则问答模型输出（docs/规则问答协议.md §4）。
 * 允许一层 Markdown 代码围栏；只返回规范化后的结果；错误摘要不回显模型原文。
 */
@Component
public class RuleQaOutputParser {

    private final ObjectMapper objectMapper;

    public RuleQaOutputParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ParsedOutput parse(String rawContent, Set<String> allowedChapterIds, List<String> orderedChapterIds) {
        if (rawContent == null || rawContent.isBlank()) {
            throw invalid("模型输出为空");
        }
        String json = stripSingleFence(rawContent);
        if (json.isBlank()) {
            throw invalid("模型输出为空");
        }
        Object parsed;
        try {
            parsed = objectMapper.readerFor(Object.class)
                    .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
                    .readValue(json);
        } catch (RuntimeException e) {
            // 不把 Jackson 异常消息写入响应或日志，避免带出模型原文片段。
            throw invalid("模型输出不是合法 JSON 对象");
        }
        if (!(parsed instanceof Map<?, ?> root)) {
            throw invalid("模型输出不是 JSON 对象");
        }
        Object rawAnswerable = root.get("answerable");
        if (!(rawAnswerable instanceof Boolean answerable)) {
            throw invalid("answerable 必须为布尔值");
        }
        if (answerable) {
            return parseAnswerable(root, allowedChapterIds);
        }
        return parseUnanswerable(root, allowedChapterIds, orderedChapterIds);
    }

    private static ParsedOutput parseAnswerable(Map<?, ?> root, Set<String> allowedChapterIds) {
        Object rawAnswer = root.get("answer");
        if (!(rawAnswer instanceof String answer) || answer.isBlank()) {
            throw invalid("answerable=true 时 answer 必须为非空字符串");
        }
        if (answer.codePointCount(0, answer.length()) > 8000) {
            throw invalid("answerable=true 时 answer 超过 8000 字符");
        }
        Object rawCitations = root.get("citations");
        if (!(rawCitations instanceof List<?> citationItems) || citationItems.isEmpty()) {
            throw invalid("answerable=true 时 citations 必须为非空字符串数组");
        }
        List<String> citations = validateAndDedupe(citationItems, allowedChapterIds, "citations");
        if (citations.isEmpty()) {
            throw invalid("answerable=true 时 citations 必须为非空字符串数组");
        }
        // answerable=true 时候选章节固定为空数组；不把模型给出的值透传出去。
        return new ParsedOutput(true, answer, citations, List.of());
    }

    private static ParsedOutput parseUnanswerable(Map<?, ?> root, Set<String> allowedChapterIds,
                                                  List<String> orderedChapterIds) {
        Object rawCandidates = root.get("candidateChapterIds");
        if (rawCandidates == null) {
            return new ParsedOutput(false, "", List.of(), List.copyOf(orderedChapterIds));
        }
        if (!(rawCandidates instanceof List<?> candidateItems)) {
            throw invalid("candidateChapterIds 必须为字符串数组");
        }
        if (candidateItems.isEmpty()) {
            return new ParsedOutput(false, "", List.of(), List.copyOf(orderedChapterIds));
        }
        List<String> candidates = validateAndDedupe(candidateItems, allowedChapterIds, "candidateChapterIds");
        if (candidates.isEmpty()) {
            return new ParsedOutput(false, "", List.of(), List.copyOf(orderedChapterIds));
        }
        // answerable=false 时忽略模型解释文本与 citations，固定返回空串与空数组。
        return new ParsedOutput(false, "", List.of(), candidates);
    }

    private static List<String> validateAndDedupe(List<?> items, Set<String> allowedChapterIds, String field) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (Object item : items) {
            if (!(item instanceof String id) || id.isBlank() || !allowedChapterIds.contains(id)) {
                throw invalid(field + " 包含不在本次候选片段中的 ruleChapterId");
            }
            result.add(id);
        }
        return new ArrayList<>(result);
    }

    private static String stripSingleFence(String rawContent) {
        String text = rawContent.strip();
        if (!text.startsWith("```")) {
            return text;
        }
        int firstLineEnd = text.indexOf('\n');
        if (firstLineEnd < 0) {
            throw invalid("模型输出 Markdown 代码围栏不完整");
        }
        String header = text.substring(3, firstLineEnd).strip();
        if (!header.isEmpty() && !header.equalsIgnoreCase("json")) {
            throw invalid("模型输出 Markdown 代码围栏语言标识不合法");
        }
        if (!text.endsWith("```")) {
            throw invalid("模型输出 Markdown 代码围栏不完整");
        }
        int closingStart = text.length() - 3;
        if (closingStart <= firstLineEnd) {
            throw invalid("模型输出 Markdown 代码围栏内没有 JSON");
        }
        String inner = text.substring(firstLineEnd + 1, closingStart);
        if (inner.contains("```")) {
            throw invalid("模型输出只能包含一层 Markdown 代码围栏");
        }
        return inner.strip();
    }

    private static BizException invalid(String reason) {
        return new BizException(ErrorCode.MODEL_FAILED, "模型输出非法：" + reason, HttpStatus.BAD_GATEWAY);
    }

    public record ParsedOutput(
            boolean answerable,
            String answer,
            List<String> citations,
            List<String> candidateChapterIds) {
    }
}
