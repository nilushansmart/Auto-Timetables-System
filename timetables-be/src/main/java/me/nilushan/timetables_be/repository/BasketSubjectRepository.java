package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.BasketSubject;
import me.nilushan.timetables_be.model.entity.BasketSubjectId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;

@Repository
public interface BasketSubjectRepository extends JpaRepository<BasketSubject, BasketSubjectId> {
    List<BasketSubject> findByIdBasketId(Long basketId);
    List<BasketSubject> findByIdBasketIdIn(Collection<Long> basketIds);
}
