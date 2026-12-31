package upstream.userachievement;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import upstream.exceptions.ResourceNotFoundException;
import upstream.model.BaseService;
import upstream.statistic.Achievement;
import upstream.statistic.AchievementService;
import upstream.statistic.AchievementUnlocker;
import org.springframework.transaction.annotation.Transactional;
import upstream.user.User;
import upstream.user.UserService;

@Service
public class UserAchievementService extends BaseService<UserAchievement,Integer>{

    UserAchievementRepository repo;
    UserService userService;
    AchievementService achievementService;
    private final AchievementUnlocker achievementUnlocker;

    @Autowired
    public UserAchievementService( UserAchievementRepository userAchievementRepository, @Lazy UserService userService, @Lazy AchievementService achievementService, AchievementUnlocker achievementUnlocker) {
        super(userAchievementRepository);
        this.repo = userAchievementRepository;
        this.userService = userService;
        this.achievementService = achievementService;
        this.achievementUnlocker = achievementUnlocker;
    }

    public List<UserAchievement> findByUserId(Integer userId) throws ResourceNotFoundException {
        if (userId == null) {
            throw new ResourceNotFoundException("User ID cannot be null.");
        }
        return this.repo.findByUserId(userId);
    }

    public UserAchievement findByUserandAchievement(User user, Achievement achievement) throws ResourceNotFoundException {
        if (user == null || achievement == null) {
            throw new ResourceNotFoundException("Neither user nor achievement can be null.");
        }
        return this.repo.findByUserIdAndAchievementId(user.getId(), achievement.getId());
    }

    public void unlockAchievements(List<User> users) {
        List<Achievement> achievements = this.achievementService.findAll();
        List<UserAchievement> toSave = new ArrayList<>();
        for(User user:users) {
            List<Integer> currentAchievements = this.repo.findAchievementIdsByUserId(user.getId());
            for(Achievement a:achievements) {
                Boolean alreadyAchieved = currentAchievements.stream().anyMatch(ua -> ua.equals(a.getId()));
                if(!alreadyAchieved && this.achievementUnlocker.checkUnlock(user, a))
                    toSave.add(new UserAchievement(user, a));
            }
        }
        this.saveAll(toSave);
    }

    @Transactional
    public UserAchievement unlockRules(String username) {
        User u = this.userService.findUserByName(username);
        Achievement a = this.achievementService.findById(4);
        UserAchievement ua = new UserAchievement(u, a);
        UserAchievement repeated = this.findByUserandAchievement(u, a);
        if(repeated != null) throw new IllegalArgumentException("User already has that achievement");
        return this.save(ua);
    }

    @Transactional
    public void unlockAchievements(Integer userId) {
        List<User> user = List.of(this.userService.findById(userId));
        this.unlockAchievements(user);
    }

    @Transactional
	public List<Achievement> findUserAchievements(Integer userId) {
		this.unlockAchievements(userId);
		return this.findByUserId(userId).stream().map(ua -> ua.getAchievement()).toList();
	}
}