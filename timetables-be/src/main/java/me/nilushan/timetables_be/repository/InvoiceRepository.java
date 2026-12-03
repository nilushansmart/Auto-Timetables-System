package me.nilushan.timetables_be.repository;

import me.nilushan.timetables_be.model.entity.Invoice;
import me.nilushan.timetables_be.model.enums.InvoiceStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface InvoiceRepository extends JpaRepository<Invoice, Long> {
    Page<Invoice> findAllByOrderByCreatedAtDesc(Pageable pageable);
    Page<Invoice> findByStatusOrderByCreatedAtDesc(InvoiceStatus status, Pageable pageable);
    Page<Invoice> findBySchoolIdOrderByCreatedAtDesc(Long schoolId, Pageable pageable);
    Page<Invoice> findBySchoolIdAndStatusOrderByCreatedAtDesc(Long schoolId, InvoiceStatus status, Pageable pageable);
    List<Invoice> findBySchoolIdOrderByCreatedAtDesc(Long schoolId);
    Optional<Invoice> findBySchoolIdAndId(Long schoolId, Long id);
}
