package al.hackathon.onboarding.today;

import org.springframework.data.jpa.repository.JpaRepository;

public interface TodaySeenRepository extends JpaRepository<TodaySeen, String> {
}
