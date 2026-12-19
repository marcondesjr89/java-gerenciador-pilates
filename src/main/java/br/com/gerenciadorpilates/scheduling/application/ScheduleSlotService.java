package br.com.gerenciadorpilates.scheduling.application;

import br.com.gerenciadorpilates.identityaccess.domain.AppUser;
import br.com.gerenciadorpilates.identityaccess.domain.InstructorSpecialty;
import br.com.gerenciadorpilates.identityaccess.domain.UserRole;
import br.com.gerenciadorpilates.identityaccess.infrastructure.AppUserRepository;
import br.com.gerenciadorpilates.platform.config.ApplicationProperties;
import br.com.gerenciadorpilates.platform.domain.ResourceNotFoundException;
import br.com.gerenciadorpilates.scheduling.api.CreateScheduleSlotRequest;
import br.com.gerenciadorpilates.scheduling.api.ScheduleSlotResponse;
import br.com.gerenciadorpilates.scheduling.domain.ScheduleSlot;
import br.com.gerenciadorpilates.scheduling.infrastructure.ScheduleBlockRepository;
import br.com.gerenciadorpilates.scheduling.infrastructure.ScheduleSlotRepository;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ScheduleSlotService {

    private final ScheduleSlotRepository slotRepository;
    private final ScheduleBlockRepository blockRepository;
    private final AppUserRepository userRepository;
    private final ApplicationProperties applicationProperties;

    public ScheduleSlotService(
            ScheduleSlotRepository slotRepository,
            ScheduleBlockRepository blockRepository,
            AppUserRepository userRepository,
            ApplicationProperties applicationProperties
    ) {
        this.slotRepository = slotRepository;
        this.blockRepository = blockRepository;
        this.userRepository = userRepository;
        this.applicationProperties = applicationProperties;
    }

    @Transactional
    public ScheduleSlotResponse create(CreateScheduleSlotRequest request) {
        if (!request.endTime().isAfter(request.startTime())) {
            throw new IllegalArgumentException("O horario final deve ser maior que o horario inicial.");
        }

        AppUser instructor = userRepository.findById(request.instructorUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Instrutor nao encontrado."));

        if (instructor.getRole() != UserRole.INSTRUCTOR) {
            throw new IllegalArgumentException("O usuario informado nao possui perfil de instrutor.");
        }

        if (!instructor.getSpecialties().contains(request.requiredSpecialty())) {
            throw new IllegalArgumentException("O instrutor nao possui a especialidade exigida para este horario.");
        }

        boolean hasConflict = !slotRepository.findOverlappingSlots(
                request.instructorUserId(),
                request.startTime(),
                request.endTime()
        ).isEmpty();

        if (hasConflict) {
            throw new IllegalArgumentException("Ja existe um horario conflitante para este instrutor.");
        }

        boolean hasBlockConflict = !blockRepository.findOverlappingBlocks(
                request.instructorUserId(),
                request.startTime(),
                request.endTime()
        ).isEmpty();
        if (hasBlockConflict) {
            throw new IllegalArgumentException("Existe um bloqueio ativo no intervalo informado.");
        }

        ScheduleSlot slot = new ScheduleSlot(
                UUID.randomUUID(),
                instructor.getId(),
                instructor.getFullName(),
                request.requiredSpecialty(),
                request.startTime(),
                request.endTime(),
                request.capacity()
        );

        return ScheduleSlotResponse.from(slotRepository.save(slot));
    }

    @Transactional(readOnly = true)
    public List<ScheduleSlotResponse> listByDate(LocalDate date) {
        ZoneId studioZone = ZoneId.of(applicationProperties.timezone());
        OffsetDateTime start = date.atStartOfDay(studioZone).toOffsetDateTime();
        OffsetDateTime end = date.plusDays(1).atStartOfDay(studioZone).toOffsetDateTime();
        return slotRepository.findAllByStartTimeBetweenOrderByStartTimeAsc(start, end)
                .stream()
                .map(ScheduleSlotResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ScheduleSlotResponse> listPortalByDate(LocalDate date) {
        ZoneId studioZone = ZoneId.of(applicationProperties.timezone());
        OffsetDateTime start = date.atStartOfDay(studioZone).toOffsetDateTime();
        OffsetDateTime end = date.plusDays(1).atStartOfDay(studioZone).toOffsetDateTime();
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        return slotRepository.findAllByStartTimeBetweenOrderByStartTimeAsc(start, end)
                .stream()
                .filter(slot -> slot.getStartTime().isAfter(now))
                .map(ScheduleSlotResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public ScheduleSlot getEntityById(UUID slotId) {
        return slotRepository.findById(slotId)
                .orElseThrow(() -> new ResourceNotFoundException("Horario nao encontrado."));
    }
}
