package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.OfficerSchoolAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface OfficerSchoolAssignmentRepository extends JpaRepository<OfficerSchoolAssignment, Long> {
    List<OfficerSchoolAssignment> findByUserId(Long userId);
    void deleteByUserId(Long userId);
}
