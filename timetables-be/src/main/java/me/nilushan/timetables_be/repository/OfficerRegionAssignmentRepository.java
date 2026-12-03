package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.OfficerRegionAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface OfficerRegionAssignmentRepository extends JpaRepository<OfficerRegionAssignment, Long> {
    List<OfficerRegionAssignment> findByUserId(Long userId);
    void deleteByUserId(Long userId);
}
