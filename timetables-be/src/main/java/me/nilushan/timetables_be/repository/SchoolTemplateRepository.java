package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.SchoolTemplate;
import me.nilushan.timetables_be.model.enums.SchoolType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SchoolTemplateRepository extends JpaRepository<SchoolTemplate, Long> {
    Optional<SchoolTemplate> findByCode(String code);
    Optional<SchoolTemplate> findFirstBySchoolTypeAndActiveTrue(SchoolType schoolType);
    List<SchoolTemplate> findByActiveTrueOrderByIdAsc();
}
