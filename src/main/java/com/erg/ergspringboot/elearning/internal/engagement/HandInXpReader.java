package com.erg.ergspringboot.elearning.internal.engagement;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/** What a topic is worth, for the assignment cards ("+N XP"). */
@Component
public class HandInXpReader {

    private final RankModuleBudget budget;

    public HandInXpReader(JdbcTemplate jdbc) {
        this.budget = new RankModuleBudget(new NamedParameterJdbcTemplate(jdbc));
    }

    /** Quiz id to the questions of its Module, for {@link #topicXp}. */
    public Map<String, Integer> moduleQuestions(String tenantId, Collection<String> quizIds) {
        List<String> ids = quizIds.stream().filter(Objects::nonNull).distinct().toList();
        return budget.moduleQuestions(tenantId, ids);
    }

    /** The XP of a whole hand-in with {@code questions} questions; the fallback price when either count is unknown. */
    public static int topicXp(Integer questions, Integer moduleQuestions) {
        int xp = RankTopicXp.topicXp(questions, moduleQuestions);
        return xp > 0 ? xp : RankTopicXp.TOPIC_XP_FALLBACK;
    }
}
