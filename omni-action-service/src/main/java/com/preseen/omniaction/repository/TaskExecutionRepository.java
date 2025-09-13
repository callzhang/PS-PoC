package com.preseen.omniaction.repository;

import com.preseen.omniaction.entity.TaskExecution;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface TaskExecutionRepository extends JpaRepository<TaskExecution, Long> {
    Optional<TaskExecution> findByExecutionDataId(String executionDataId);
    boolean existsByExecutionDataId(String executionDataId);
}
