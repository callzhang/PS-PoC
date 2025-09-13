package com.preseen.omnimain.repository;

import com.preseen.omnimain.entity.OmniExecution;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface OmniExecutionRepository extends JpaRepository<OmniExecution, Long> {
    OmniExecution findByExecutionId(String executionId);
}
