package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.TeacherAbsence;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface TeacherAbsenceRepository extends JpaRepository<TeacherAbsence, Long> {
    Optional<TeacherAbsence> findBySchoolIdAndId(Long schoolId, Long id);
    Optional<TeacherAbsence> findBySchoolIdAndTeacherIdAndAbsentDate(Long schoolId, Long teacherId, LocalDate absentDate);
    List<TeacherAbsence> findBySchoolIdAndAbsentDate(Long schoolId, LocalDate absentDate);
    List<TeacherAbsence> findBySchoolIdAndAbsentDateBetweenOrderByAbsentDateDescTeacherIdAsc(
            Long schoolId, LocalDate from, LocalDate to);
    List<TeacherAbsence> findBySchoolIdAndTeacherIdAndAbsentDateBetweenOrderByAbsentDateAsc(
            Long schoolId, Long teacherId, LocalDate from, LocalDate to);
    Page<TeacherAbsence> findBySchoolIdOrderByAbsentDateDescIdDesc(Long schoolId, Pageable pageable);
}
