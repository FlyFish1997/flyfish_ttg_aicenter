package com.flyfish.aicenter.ruleqa;

import java.util.List;

/**
 * 规则问答协议 v1.0 的请求与响应结构。
 * 字段口径见 docs/规则问答协议.md §3、§4；请求在进入服务层前已由 RuleQaService 严格校验并规范化。
 */
public final class RuleQaDtos {

    private RuleQaDtos() {
    }

    public record RuleQaRequest(
            String protocolVersion,
            String requestId,
            String question,
            Book book,
            List<Chunk> chunks) {
    }

    public record Book(
            String ruleBookId,
            String bookName,
            String edition) {
    }

    public record Chunk(
            String chunkId,
            String ruleChapterId,
            String chapterNo,
            String chapterTitle,
            String volumeNo,
            String volumeTitle,
            String text) {
    }

    public record RuleQaResult(
            String protocolVersion,
            String requestId,
            boolean answerable,
            String answer,
            List<String> citations,
            List<String> candidateChapterIds) {
    }
}
