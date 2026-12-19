package br.com.gerenciadorpilates.clinical.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import br.com.gerenciadorpilates.clinical.api.CreateStudentProgressEntryRequest;
import br.com.gerenciadorpilates.clinical.api.StudentProgressEntryResponse;
import br.com.gerenciadorpilates.clinical.api.UpdateStudentProgressEntryRequest;
import br.com.gerenciadorpilates.clinical.domain.StudentProgressEntry;
import br.com.gerenciadorpilates.clinical.infrastructure.StudentAnamnesisRepository;
import br.com.gerenciadorpilates.clinical.infrastructure.StudentProgressEntryRepository;
import br.com.gerenciadorpilates.identityaccess.domain.AppUser;
import br.com.gerenciadorpilates.identityaccess.domain.InstructorSpecialty;
import br.com.gerenciadorpilates.identityaccess.domain.UserRole;
import br.com.gerenciadorpilates.identityaccess.infrastructure.AppUserRepository;
import br.com.gerenciadorpilates.platform.config.ApplicationProperties;
import br.com.gerenciadorpilates.scheduling.api.InstructorDayScheduleResponse;
import br.com.gerenciadorpilates.scheduling.application.InstructorDayScheduleService;
import br.com.gerenciadorpilates.scheduling.domain.ScheduleBooking;
import br.com.gerenciadorpilates.scheduling.domain.ScheduleBookingStatus;
import br.com.gerenciadorpilates.scheduling.domain.ScheduleSlot;
import br.com.gerenciadorpilates.scheduling.infrastructure.ScheduleBookingRepository;
import br.com.gerenciadorpilates.scheduling.infrastructure.ScheduleSlotRepository;
import br.com.gerenciadorpilates.students.infrastructure.StudentRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class StudentProgressEntryBookingTest {

    @Test
    void shouldRejectDuplicateProgressEntryForSameBooking() {
        StudentProgressEntryRepository progressEntryRepository = mock(StudentProgressEntryRepository.class);
        StudentRepository studentRepository = mock(StudentRepository.class);
        AppUserRepository userRepository = mock(AppUserRepository.class);
        StudentProgressEntryService service = new StudentProgressEntryService(
                progressEntryRepository,
                studentRepository,
                userRepository
        );

        UUID studentId = UUID.randomUUID();
        UUID bookingId = UUID.randomUUID();
        AppUser instructor = new AppUser(UUID.randomUUID(), "Instrutor", "inst@studio.local", "hash", UserRole.INSTRUCTOR, true);

        when(studentRepository.existsById(studentId)).thenReturn(true);
        when(userRepository.findByEmailIgnoreCaseAndActiveTrue("inst@studio.local")).thenReturn(Optional.of(instructor));
        when(progressEntryRepository.findByBookingId(bookingId)).thenReturn(Optional.of(
                new StudentProgressEntry(
                        UUID.randomUUID(),
                        studentId,
                        bookingId,
                        instructor.getId(),
                        instructor.getFullName(),
                        OffsetDateTime.parse("2026-12-19T13:00:00Z"),
                        "Evolucao existente",
                        70,
                        75,
                        1
                )
        ));

        CreateStudentProgressEntryRequest request = new CreateStudentProgressEntryRequest(
                OffsetDateTime.parse("2026-12-19T13:10:00Z"),
                "Tentativa duplicada",
                80,
                80,
                0,
                bookingId
        );

        assertThatThrownBy(() -> service.create(studentId, "inst@studio.local", request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Ja existe uma evolucao registrada para esta aula");

        verify(progressEntryRepository, never()).save(any());
    }

    @Test
    void shouldUpdateExistingProgressEntryWithoutDuplicating() {
        StudentProgressEntryRepository progressEntryRepository = mock(StudentProgressEntryRepository.class);
        StudentRepository studentRepository = mock(StudentRepository.class);
        AppUserRepository userRepository = mock(AppUserRepository.class);
        StudentProgressEntryService service = new StudentProgressEntryService(
                progressEntryRepository,
                studentRepository,
                userRepository
        );

        UUID studentId = UUID.randomUUID();
        UUID entryId = UUID.randomUUID();
        UUID bookingId = UUID.randomUUID();
        StudentProgressEntry existing = new StudentProgressEntry(
                entryId,
                studentId,
                bookingId,
                UUID.randomUUID(),
                "Instrutor",
                OffsetDateTime.parse("2026-12-19T13:00:00Z"),
                "Nota antiga",
                60,
                65,
                3
        );

        when(studentRepository.existsById(studentId)).thenReturn(true);
        when(progressEntryRepository.findByIdAndStudentId(entryId, studentId)).thenReturn(Optional.of(existing));
        when(progressEntryRepository.save(any(StudentProgressEntry.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateStudentProgressEntryRequest updateRequest = new UpdateStudentProgressEntryRequest(
                "Nota corrigida apos aula",
                80,
                85,
                1
        );

        StudentProgressEntryResponse response = service.update(studentId, entryId, updateRequest);

        assertThat(response.id()).isEqualTo(entryId);
        assertThat(response.bookingId()).isEqualTo(bookingId);
        assertThat(response.instructorNotes()).isEqualTo("Nota corrigida apos aula");
        assertThat(response.flexibilityScore()).isEqualTo(80);
        assertThat(response.strengthScore()).isEqualTo(85);
        assertThat(response.painLevel()).isEqualTo(1);
    }

    @Test
    void instructorDayScheduleShouldExposeBookingProgressEntryIndependentlyFromHistoricalLatestEntry() {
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
        UUID slotId = UUID.randomUUID();
        UUID studentId = UUID.randomUUID();
        UUID previousDayBookingId = UUID.randomUUID();
        UUID futureBookingId = UUID.randomUUID();

        ScheduleSlot futureSlot = new ScheduleSlot(
                slotId,
                instructorId,
                "Instrutor",
                InstructorSpecialty.PILATES_SOLO,
                OffsetDateTime.parse("2026-12-20T13:00:00Z"),
                OffsetDateTime.parse("2026-12-20T14:00:00Z"),
                4
        );
        ScheduleBooking futureBooking = new ScheduleBooking(
                futureBookingId,
                slotId,
                studentId,
                "Aluno Teste"
        );
        StudentProgressEntry previousDayEntry = new StudentProgressEntry(
                UUID.randomUUID(),
                studentId,
                previousDayBookingId,
                instructorId,
                "Instrutor",
                OffsetDateTime.parse("2026-12-19T13:00:00Z"),
                "Evolucao de ontem",
                70,
                70,
                0
        );

        when(slotRepository.findAllByInstructorUserIdAndStartTimeBetweenOrderByStartTimeAsc(any(), any(), any()))
                .thenReturn(List.of(futureSlot));
        when(bookingRepository.findAllBySlotIdInAndStatusOrderByCreatedAtAsc(List.of(slotId), ScheduleBookingStatus.BOOKED))
                .thenReturn(List.of(futureBooking));
        when(anamnesisRepository.findAllByStudentIdIn(List.of(studentId))).thenReturn(List.of());
        when(progressEntryRepository.findLatestByStudentIds(List.of(studentId))).thenReturn(List.of(previousDayEntry));
        when(progressEntryRepository.findAllByBookingIdIn(List.of(futureBookingId))).thenReturn(List.of());

        InstructorDayScheduleResponse daySchedule = service.getDaySchedule(instructorId, LocalDate.of(2026, 12, 20));
        var clinicalSummary = daySchedule.slots().getFirst().bookings().getFirst().clinicalSummary();

        assertThat(clinicalSummary.latestProgressEntry()).isNotNull();
        assertThat(clinicalSummary.bookingProgressEntry()).isNull();
    }
}
