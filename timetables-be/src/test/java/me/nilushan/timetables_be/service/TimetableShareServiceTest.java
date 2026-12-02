package me.nilushan.timetables_be.service;

import me.nilushan.timetables_be.dto.timetable.ShareLinkResponse;
import me.nilushan.timetables_be.exception.BadRequestException;
import me.nilushan.timetables_be.exception.ResourceNotFoundException;
import me.nilushan.timetables_be.model.entity.TimetableShare;
import me.nilushan.timetables_be.model.entity.TimetableVersion;
import me.nilushan.timetables_be.model.enums.VersionStatus;
import me.nilushan.timetables_be.repository.*;
import me.nilushan.timetables_be.security.TenantContext;
import me.nilushan.timetables_be.service.impl.TimetableShareServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TimetableShareServiceTest {

    @Mock private TimetableShareRepository shareRepository;
    @Mock private TimetableVersionRepository versionRepository;
    @Mock private SchoolRepository schoolRepository;
    @Mock private TermRepository termRepository;
    @Mock private AcademicYearRepository academicYearRepository;
    @Mock private TimeSlotRepository timeSlotRepository;
    @Mock private TimetableService timetableService;
    @Mock private PlatformTransactionManager transactionManager;

    private TimetableShareServiceImpl shareService;

    @BeforeEach
    void setUp() {
        shareService = new TimetableShareServiceImpl(
                shareRepository, versionRepository, schoolRepository,
                termRepository, academicYearRepository, timeSlotRepository,
                timetableService, transactionManager
        );
        TenantContext.setSchoolId(1L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void createShareLink_requiresPublishedStatus() {
        when(versionRepository.findBySchoolIdAndId(1L, 10L)).thenReturn(Optional.of(
                TimetableVersion.builder().id(10L).schoolId(1L).status(VersionStatus.DRAFT).build()
        ));

        assertThatThrownBy(() -> shareService.createOrGetShareLink(10L))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void createAndRevokeShareLink_generatesTokenAndRevokesCleanly() {
        when(versionRepository.findBySchoolIdAndId(1L, 11L)).thenReturn(Optional.of(
                TimetableVersion.builder().id(11L).schoolId(1L).status(VersionStatus.PUBLISHED).build()
        ));
        when(shareRepository.findFirstBySchoolIdAndVersionIdAndActiveTrueOrderByCreatedAtDesc(1L, 11L))
                .thenReturn(Optional.empty());
        when(shareRepository.save(any())).thenAnswer(inv -> {
            TimetableShare s = inv.getArgument(0);
            s.setId(99L);
            return s;
        });

        ShareLinkResponse created = shareService.createOrGetShareLink(11L);
        assertThat(created.active()).isTrue();
        assertThat(created.token()).hasSizeGreaterThanOrEqualTo(24);

        TimetableShare activeEntity = TimetableShare.builder()
                .id(99L).schoolId(1L).versionId(11L).token(created.token()).active(true).build();
        when(shareRepository.findBySchoolIdAndVersionIdAndActiveTrueOrderByCreatedAtDesc(1L, 11L))
                .thenReturn(List.of(activeEntity));

        shareService.revokeShareLink(11L);
        assertThat(activeEntity.getActive()).isFalse();
        assertThat(activeEntity.getRevokedAt()).isNotNull();
        verify(shareRepository).saveAll(List.of(activeEntity));
    }

    @Test
    void getPublicTimetable_whenTokenInvalidOrRevoked_throwsNotFound() {
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        when(shareRepository.resolveActiveShare("missing-token")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> shareService.getPublicTimetable("missing-token"))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
