package al.hackathon.onboarding.review;

import al.hackathon.onboarding.domain.DecisionType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DecisionRepository extends JpaRepository<DecisionEntity, Long> {

    List<DecisionEntity> findByCaseIdOrderByDecidedAtDescIdDesc(String caseId);

    Optional<DecisionEntity> findFirstByCaseIdAndDecisionTypeNotOrderByDecidedAtDescIdDesc(String caseId, DecisionType excluded);
}
