package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.ConstraintConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ConstraintConfigRepository extends JpaRepository<ConstraintConfig, Long> {
    List<ConstraintConfig> findBySchoolId(Long schoolId);
    Optional<ConstraintConfig> findBySchoolIdAndConstraintCode(Long schoolId, String constraintCode);
}
