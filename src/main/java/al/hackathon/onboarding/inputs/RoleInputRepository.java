package al.hackathon.onboarding.inputs;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RoleInputRepository extends JpaRepository<RoleInputEntity, Long> {

    List<RoleInputEntity> findByCaseIdOrderByCreatedAtAscIdAsc(String caseId);

    List<RoleInputEntity> findAllByOrderByCreatedAtDescIdDesc();

    List<RoleInputEntity> findByAcknowledgedAtIsNullOrderByCreatedAtDescIdDesc();
}
