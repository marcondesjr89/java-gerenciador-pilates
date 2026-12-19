package br.com.gerenciadorpilates.scheduling.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.gerenciadorpilates.clinical.infrastructure.StudentAnamnesisRepository;
import br.com.gerenciadorpilates.clinical.infrastructure.StudentProgressEntryRepository;
import br.com.gerenciadorpilates.identityaccess.infrastructure.AppUserRepository;
import br.com.gerenciadorpilates.platform.config.ApplicationProperties;
import br.com.gerenciadorpilates.scheduling.infrastructure.ScheduleBlockRepository;
import br.com.gerenciadorpilates.scheduling.infrastructure.ScheduleBookingRepository;
import br.com.gerenciadorpilates.scheduling.infrastructure.ScheduleSlotRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ScheduleTimezoneTest {

    @Test
    void scheduleSlotServiceShouldQueryDayWindowUsingStudioTimezone() {
        ScheduleSlotRepository slotRepository = mock(ScheduleSlotRepository.class);
        ScheduleBlockRepository blockRepository = mock(ScheduleBlockRepository.class);
        AppUserRepository userRepository = mock(AppUserRepository.class);
        ApplicationProperties properties = new ApplicationProperties("Gerenciador Pilates", "America/Fortaleza");
        ScheduleSlotService service = new ScheduleSlotService(slotRepository, blockRepository, userRepository, properties);

        when(slotRepository.findAllByStartTimeBetweenOrderByStartTimeAsc(any(), any())).thenReturn(List.of());

        service.listByDate(LocalDate.of(2026, 12, 18));

        ArgumentCaptor<OffsetDateTime> startCaptor = ArgumentCaptor.forClass(OffsetDateTime.class);
        ArgumentCaptor<OffsetDateTime> endCaptor = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(slotRepository).findAllByStartTimeBetweenOrderByStartTimeAsc(startCaptor.capture(), endCaptor.capture());

        assertThat(startCaptor.getValue().withOffsetSameInstant(ZoneOffset.UTC))
                .isEqualTo(OffsetDateTime.parse("2026-12-18T03:00:00Z"));
        assertThat(endCaptor.getValue().withOffsetSameInstant(ZoneOffset.UTC))
                .isEqualTo(OffsetDateTime.parse("2026-12-19T03:00:00Z"));
    }

    @Test
    void instructorDayScheduleServiceShouldQueryDayWindowUsingStudioTimezone() {
        ScheduleSlotRepository slotRepository = mock(ScheduleSlotRepository.class);
        ScheduleBookingRepository bookingRepository = mock(ScheduleBookingRepository.class);
        StudentAnamnesisRepository anamnesisRepository = mock(StudentAnamnesisRepository.class);
        StudentProgressEntryRepository progressEntryRepository = mock(StudentProgressEntryRepository.class);
        ApplicationProperties properties = new ApplicationProperties("Gerenciador Pilates", "America/Fortaleza");
        InstructorDayScheduleService service = new InstructorDayScheduleService(
                slotRepository,
                bookingRepository,
                anamnesisRepository,
                progressEntryRepository,
                properties
        );

        UUID instructorId = UUID.randomUUID();
        when(slotRepository.findAllByInstructorUserIdAndStartTimeBetweenOrderByStartTimeAsc(eq(instructorId), any(), any()))
                .thenReturn(List.of());

        service.getDaySchedule(instructorId, LocalDate.of(2026, 12, 18));

        ArgumentCaptor<OffsetDateTime> startCaptor = ArgumentCaptor.forClass(OffsetDateTime.class);
        ArgumentCaptor<OffsetDateTime> endCaptor = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(slotRepository).findAllByInstructorUserIdAndStartTimeBetweenOrderByStartTimeAsc(
                eq(instructorId),
                startCaptor.capture(),
                endCaptor.capture()
        );

        assertThat(startCaptor.getValue().withOffsetSameInstant(ZoneOffset.UTC))
                .isEqualTo(OffsetDateTime.parse("2026-12-18T03:00:00Z"));
        assertThat(endCaptor.getValue().withOffsetSameInstant(ZoneOffset.UTC))
                .isEqualTo(OffsetDateTime.parse("2026-12-19T03:00:00Z"));
    }

    @Test
    void scheduleBlockServiceShouldQueryDayWindowUsingStudioTimezone() {
        ScheduleBlockRepository blockRepository = mock(ScheduleBlockRepository.class);
        ScheduleSlotRepository slotRepository = mock(ScheduleSlotRepository.class);
        AppUserRepository userRepository = mock(AppUserRepository.class);
        ApplicationProperties properties = new ApplicationProperties("Gerenciador Pilates", "America/Fortaleza");
        ScheduleBlockService service = new ScheduleBlockService(blockRepository, slotRepository, userRepository, properties);

        when(blockRepository.findAllByStartTimeBetweenOrderByStartTimeAsc(any(), any())).thenReturn(List.of());

        service.listByDate(LocalDate.of(2026, 12, 18));

        ArgumentCaptor<OffsetDateTime> startCaptor = ArgumentCaptor.forClass(OffsetDateTime.class);
        ArgumentCaptor<OffsetDateTime> endCaptor = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(blockRepository).findAllByStartTimeBetweenOrderByStartTimeAsc(startCaptor.capture(), endCaptor.capture());

        assertThat(startCaptor.getValue().withOffsetSameInstant(ZoneOffset.UTC))
                .isEqualTo(OffsetDateTime.parse("2026-12-18T03:00:00Z"));
        assertThat(endCaptor.getValue().withOffsetSameInstant(ZoneOffset.UTC))
                .isEqualTo(OffsetDateTime.parse("2026-12-19T03:00:00Z"));
    }
}
