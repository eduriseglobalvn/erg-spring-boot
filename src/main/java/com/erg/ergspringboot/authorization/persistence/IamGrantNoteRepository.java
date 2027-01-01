package com.erg.ergspringboot.authorization.persistence;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface IamGrantNoteRepository extends JpaRepository<IamGrantNote, String> {

    Optional<IamGrantNote> findByTenantIdAndAssignmentId(String tenantId, String assignmentId);
}
