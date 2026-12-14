package com.smartedu;

import com.smartedu.modules.ai_integration.dto.AiDtos.*;
import com.smartedu.modules.ai_integration.entity.*;
import com.smartedu.modules.ai_integration.service.*;
import com.smartedu.modules.user_management.entity.User;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest
@Transactional
class SavedSetDeletionTest {
    @Autowired EntityManager em;
    @Autowired QuizService quizzes;
    @Autowired AiQuestionService ai;

    private Question sample(User user, String title) {
        QuestionSet set = QuestionSet.builder().user(user).title(title).setStatus("SAVED").build();
        Question question = Question.builder().questionSet(set).content(title)
                .questionType("TRUE_FALSE").displayOrder(1).build();
        set.getQuestions().add(question);
        for (int i = 1; i <= 2; i++) {
            question.getOptions().add(QuestionOption.builder().question(question)
                    .optionLabel(i == 1 ? "A" : "B").content(i == 1 ? "True" : "False")
                    .displayOrder(i).isCorrect(i == 1).build());
        }
        em.persist(set);
        return question;
    }

    private Long session(User user, Question... questions) {
        ReviewSession session = ReviewSession.builder().user(user).build();
        for (Question question : questions) {
            session.getItems().add(ReviewSessionItem.builder().reviewSession(session).question(question).build());
        }
        em.persist(session);
        return session.getId();
    }

    @Test void deletesOnlyOwnedSetAndItsReviewItemsButPreservesResult() {
        List<User> users = em.createQuery("select u from User u", User.class).setMaxResults(2).getResultList();
        User owner = users.get(0);
        Question target = sample(owner, "Delete test");
        Question keep = sample(owner, "Keep test");
        Long id = target.getQuestionSet().getId();
        Long only = session(owner, target);
        Long mixed = session(owner, target, keep);
        CreateQuizRequest start = new CreateQuizRequest();
        start.setQuestionSetId(id);
        Long attempt = (Long) quizzes.createAndStartQuiz(owner, start).get("sessionId");
        quizzes.submitAttempt(owner, attempt, new SubmitQuizRequest());
        em.flush();
        em.clear();
        assertThat(quizzes.getWrongQuestions(owner, null, id, null)).hasSize(1);
        quizzes.deleteSavedSet(owner, id);
        em.flush();
        em.clear();
        assertThat(quizzes.getWrongQuestions(owner, null, id, null)).isEmpty();
        assertThat(em.find(ReviewSession.class, only)).isNull();
        assertThat(em.find(ReviewSession.class, mixed).getItems()).extracting(i -> i.getQuestion().getId())
                .containsExactly(keep.getId());
        assertThat(quizzes.getAttemptDetail(owner, attempt)).isNotNull();
        assertThatThrownBy(() -> ai.getQuestionSetDetail(owner, id)).hasMessageContaining("xóa");
        assertThatThrownBy(() -> quizzes.createAndStartQuiz(owner, start)).hasMessageContaining("xóa");
        assertThatThrownBy(() -> quizzes.createWrongAnswersReviewSession(owner, attempt)).hasMessageContaining("xóa");
        assertThatThrownBy(() -> quizzes.deleteSavedSet(users.get(1), keep.getQuestionSet().getId()))
                .hasMessageContaining("Không tìm thấy");
    }
}
