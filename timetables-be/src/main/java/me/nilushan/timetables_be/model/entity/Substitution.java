package me.nilushan.timetables_be.model.entity;

import jakarta.persistence.*;
import lombok.*;
import me.nilushan.timetables_be.model.enums.SubstitutionOutcome;
import org.hibernate.annotations.JdbcType;
import org.hibernate.dialect.PostgreSQLEnumJdbcType;

import java.time.OffsetDateTime;

@Entity
@Table(name = "substitution")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Substitution {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @Column(name = "school_id", nullable = false)
    private Long schoolId;

    @Column(name = "absence_id", nullable = false)
    private Long absenceId;

    @Column(name = "timetable_entry_id", nullable = false)
    private Long timetableEntryId;

    @Column(name = "substitute_teacher_id")
    private Long substituteTeacherId;

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "outcome", nullable = false, columnDefinition = "substitution_outcome")
    @Builder.Default
    private SubstitutionOutcome outcome = SubstitutionOutcome.ASSIGNED;

    @Column(name = "merged_into_entry_id")
    private Long mergedIntoEntryId;

    @Column(name = "notes", length = 300)
    private String notes;

    @Column(name = "assigned_by")
    private Long assignedBy;

    @Column(name = "assigned_at", nullable = false)
    @Builder.Default
    private OffsetDateTime assignedAt = OffsetDateTime.now();

    @Column(name = "updated_at", nullable = false)
    @Builder.Default
    private OffsetDateTime updatedAt = OffsetDateTime.now();
}
