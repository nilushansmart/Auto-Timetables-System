package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.Substitution;
import me.nilushan.timetables_be.model.enums.SubstitutionOutcome;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface SubstitutionRepository extends JpaRepository<Substitution, Long> {

    List<Substitution> findBySchoolIdAndAbsenceId(Long schoolId, Long absenceId);

    List<Substitution> findBySchoolIdAndAbsenceIdIn(Long schoolId, Collection<Long> absenceIds);

    Optional<Substitution> findBySchoolIdAndAbsenceIdAndTimetableEntryId(
            Long schoolId, Long absenceId, Long timetableEntryId);

    @Query("""
            SELECT s FROM Substitution s
            JOIN TeacherAbsence a ON s.absenceId = a.id
            WHERE s.schoolId = :schoolId
              AND a.absentDate = :absentDate
              AND s.outcome = :outcome
            """)
    List<Substitution> findBySchoolIdAndAbsentDateAndOutcome(
            @Param("schoolId") Long schoolId,
            @Param("absentDate") LocalDate absentDate,
            @Param("outcome") SubstitutionOutcome outcome);

    @Query("""
            SELECT s FROM Substitution s
            JOIN TeacherAbsence a ON s.absenceId = a.id
            WHERE s.schoolId = :schoolId
              AND s.substituteTeacherId = :teacherId
              AND a.absentDate = :absentDate
              AND s.outcome = :outcome
            """)
    List<Substitution> findDutiesForTeacherOnDate(
            @Param("schoolId") Long schoolId,
            @Param("teacherId") Long teacherId,
            @Param("absentDate") LocalDate absentDate,
            @Param("outcome") SubstitutionOutcome outcome);

    @Query("""
            SELECT s, a.absentDate FROM Substitution s
            JOIN TeacherAbsence a ON s.absenceId = a.id
            WHERE s.schoolId = :schoolId
              AND s.substituteTeacherId = :teacherId
              AND a.absentDate BETWEEN :fromDate AND :toDate
              AND s.outcome = :outcome
            """)
    List<Object[]> findDutiesForTeacherBetweenDates(
            @Param("schoolId") Long schoolId,
            @Param("teacherId") Long teacherId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            @Param("outcome") SubstitutionOutcome outcome);

    @Query("""
            SELECT s FROM Substitution s
            JOIN TeacherAbsence a ON s.absenceId = a.id
            WHERE s.schoolId = :schoolId
              AND a.absentDate BETWEEN :fromDate AND :toDate
            """)
    List<Substitution> findBySchoolIdAndAbsentDateBetween(
            @Param("schoolId") Long schoolId,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate);

    void deleteByAbsenceId(Long absenceId);
}
