package com.flyfish.aicenter.usage;

import com.flyfish.aicenter.auth.AdminUserEntity;
import com.flyfish.aicenter.common.BizException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;

/**
 * 用户维度的模型调用统计与额度检查。
 * 统计真源是 T_AI_CALL_LOG：调用次数 = 归属该用户的日志条数（含失败与连通性测试）；
 * Token 用量 = 上游 usage 上报值的合计（未上报的历史记录或响应不计入，不做估算）。
 */
@Service
public class UsageService {

    private final JdbcTemplate jdbc;

    public UsageService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record UsageStats(long callCount, long promptTokens, long completionTokens, long totalTokens) {
        public static final UsageStats ZERO = new UsageStats(0, 0, 0, 0);
    }

    @Transactional(readOnly = true)
    public UsageStats statsOf(String userId) {
        UsageStats stats = jdbc.queryForObject(
                "select count(*) as call_count,"
                        + " coalesce(sum(prompt_tokens), 0) as prompt_tokens,"
                        + " coalesce(sum(completion_tokens), 0) as completion_tokens,"
                        + " coalesce(sum(total_tokens), 0) as total_tokens"
                        + " from public.t_ai_call_log where user_id = ?",
                (rs, rowNum) -> new UsageStats(rs.getLong("call_count"), rs.getLong("prompt_tokens"),
                        rs.getLong("completion_tokens"), rs.getLong("total_tokens")), userId);
        return stats == null ? UsageStats.ZERO : stats;
    }

    @Transactional(readOnly = true)
    public Map<String, UsageStats> statsByUser() {
        Map<String, UsageStats> result = new HashMap<>();
        jdbc.query("select user_id, count(*) as call_count,"
                        + " coalesce(sum(prompt_tokens), 0) as prompt_tokens,"
                        + " coalesce(sum(completion_tokens), 0) as completion_tokens,"
                        + " coalesce(sum(total_tokens), 0) as total_tokens"
                        + " from public.t_ai_call_log where user_id is not null group by user_id",
                rs -> {
                    result.put(rs.getString("user_id"), new UsageStats(rs.getLong("call_count"),
                            rs.getLong("prompt_tokens"), rs.getLong("completion_tokens"), rs.getLong("total_tokens")));
                });
        return result;
    }

    /**
     * 模型调用前的额度闸门。只读统计，不写日志；被拒绝的请求不占用调用次数。
     * Token 额度只能按已发生的 usage 判断：当前调用若使总量超过上限，下一次调用才会被拒绝。
     */
    @Transactional(readOnly = true)
    public void ensureWithinQuota(AdminUserEntity user) {
        UsageStats usage = statsOf(user.getUserId());
        if (user.getCallLimit() != null && usage.callCount() >= user.getCallLimit()) {
            throw BizException.tooManyRequests("调用次数额度已用尽：已用 " + usage.callCount()
                    + " 次，上限 " + user.getCallLimit() + " 次");
        }
        if (user.getTokenLimit() != null && usage.totalTokens() >= user.getTokenLimit()) {
            throw BizException.tooManyRequests("Token 用量额度已用尽：已用 " + usage.totalTokens()
                    + " Token，上限 " + user.getTokenLimit() + " Token");
        }
    }
}
