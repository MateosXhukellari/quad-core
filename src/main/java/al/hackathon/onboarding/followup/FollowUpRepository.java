package al.hackathon.onboarding.followup;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FollowUpRepository extends JpaRepository<FollowUpEntity, Long> {

    List<FollowUpEntity> findAllByOrderByCreatedAtAscIdAsc();

    List<FollowUpEntity> findByCaseIdOrderByCreatedAtAscIdAsc(String caseId);

    List<FollowUpEntity> findByCaseIdAndStatusIn(String caseId, Collection<FollowUpStatus> statuses);

    List<FollowUpEntity> findByStatusIn(Collection<FollowUpStatus> statuses);
}
