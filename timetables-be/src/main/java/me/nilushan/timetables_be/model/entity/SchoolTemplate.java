package me.nilushan.timetables_be.model.entity;

import jakarta.persistence.*;
import lombok.*;
import me.nilushan.timetables_be.model.enums.SchoolType;
import org.hibernate.annotations.JdbcType;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.dialect.PostgreSQLEnumJdbcType;
import org.hibernate.type.SqlTypes;

import java.time.OffsetDateTime;

@Entity
@Table(name = "school_template")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SchoolTemplate {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "code", length = 40, nullable = false, unique = true)
    private String code;

    @Column(name = "name", length = 120, nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @JdbcType(PostgreSQLEnumJdbcType.class)
    @Column(name = "school_type", nullable = false, columnDefinition = "school_type")
    private SchoolType schoolType;

    @Column(name = "description", length = 400)
    private String description;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "time_grid_json", nullable = false, columnDefinition = "jsonb")
    private String timeGridJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "grades_json", nullable = false, columnDefinition = "jsonb")
    private String gradesJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "streams_json", nullable = false, columnDefinition = "jsonb")
    private String streamsJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "mediums_json", nullable = false, columnDefinition = "jsonb")
    private String mediumsJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "subjects_json", nullable = false, columnDefinition = "jsonb")
    private String subjectsJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "constraint_weights_json", nullable = false, columnDefinition = "jsonb")
    private String constraintWeightsJson;

    @Column(name = "active", nullable = false)
    @Builder.Default
    private Boolean active = true;

    @Column(name = "created_at", nullable = false)
    @Builder.Default
    private OffsetDateTime createdAt = OffsetDateTime.now();
}
