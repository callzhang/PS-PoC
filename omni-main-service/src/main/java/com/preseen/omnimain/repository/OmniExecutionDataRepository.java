package com.preseen.omnimain.repository;

import com.preseen.omnimain.entity.OmniExecutionData;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface OmniExecutionDataRepository extends JpaRepository<OmniExecutionData, Long> {
    OmniExecutionData findByExecutionDataId(String executionDataId);
    List<OmniExecutionData> findByStatus(String status);
    List<OmniExecutionData> findByExecutionId(String executionId);
}
