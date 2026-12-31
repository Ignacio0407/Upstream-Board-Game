package upstream.userachievement;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

import upstream.statistic.Achievement;
import upstream.statistic.Metric;
import upstream.user.Authority;
import upstream.user.User;

@DataJpaTest
class UserAchievementRepositoryTest {

    @Autowired
    private TestEntityManager entityManager;

    @Autowired
    private UserAchievementRepository userAchievementRepository;

    @Test
    void shouldReturnAchievementIdsForUserWithoutLoadingUserAchievements() {
        User user = createUser("achievement-query-user");
        User otherUser = createUser("other-achievement-query-user");
        Achievement achievement = createAchievement("query-achievement");
        Achievement otherAchievement = createAchievement("other-query-achievement");
        entityManager.persist(new UserAchievement(user, achievement));
        entityManager.persist(new UserAchievement(otherUser, otherAchievement));
        entityManager.flush();

        assertThat(userAchievementRepository.findAchievementIdsByUserId(user.getId()))
                .containsExactly(achievement.getId());
    }

    private User createUser(String name) {
        User user = new User();
        user.setName(name);
        user.setPassword("password");
        user.setAuthority(Authority.PLAYER);
        return entityManager.persist(user);
    }

    private Achievement createAchievement(String name) {
        Achievement achievement = new Achievement();
        achievement.setName(name);
        achievement.setMetric(Metric.GAMES_PLAYED);
        return entityManager.persist(achievement);
    }
}
