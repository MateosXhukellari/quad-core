package al.hackathon.onboarding.input;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CaseInputRepository extends JpaRepository<CaseInput, Long> {

    List<CaseInput> findByCaseIdOrderByCreatedAtAscIdAsc(String caseId);
}
