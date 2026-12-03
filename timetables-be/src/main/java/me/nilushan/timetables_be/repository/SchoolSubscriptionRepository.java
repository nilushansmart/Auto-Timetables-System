package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.SchoolSubscription;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SchoolSubscriptionRepository extends JpaRepository<SchoolSubscription, Long> {
    Optional<SchoolSubscription> findFirstBySchoolIdOrderByExpiresAtDesc(Long schoolId);
    List<SchoolSubscription> findBySchoolIdOrderByCreatedAtDesc(Long schoolId);
}
