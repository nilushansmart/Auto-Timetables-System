package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.SubjectBasket;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface SubjectBasketRepository extends JpaRepository<SubjectBasket, Long> {
    List<SubjectBasket> findBySchoolId(Long schoolId);
    List<SubjectBasket> findBySchoolIdAndGradeId(Long schoolId, Long gradeId);
}
