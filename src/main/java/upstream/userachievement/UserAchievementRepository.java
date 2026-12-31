package upstream.userachievement;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserAchievementRepository extends JpaRepository<UserAchievement, Integer>{

    List<UserAchievement> findByUserId(Integer userId);

    @Query("SELECT ua.achievement.id FROM UserAchievement ua WHERE ua.user.id = :userId")
    List<Integer> findAchievementIdsByUserId(@Param("userId") Integer userId);

    UserAchievement findByUserIdAndAchievementId(Integer userId, Integer achievementId);
}