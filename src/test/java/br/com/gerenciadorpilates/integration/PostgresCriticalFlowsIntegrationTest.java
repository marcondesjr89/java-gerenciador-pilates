package br.com.gerenciadorpilates.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import br.com.gerenciadorpilates.identityaccess.domain.AppUser;
import br.com.gerenciadorpilates.identityaccess.domain.InstructorSpecialty;
import br.com.gerenciadorpilates.identityaccess.domain.UserRole;
import br.com.gerenciadorpilates.identityaccess.infrastructure.AppUserRepository;
import br.com.gerenciadorpilates.students.domain.Student;
import br.com.gerenciadorpilates.students.domain.StudentLegalAcceptance;
import br.com.gerenciadorpilates.students.domain.StudentLegalAcceptanceStatus;
import br.com.gerenciadorpilates.students.domain.StudentLegalCollectionMethod;
import br.com.gerenciadorpilates.students.domain.StudentLegalTermType;
import br.com.gerenciadorpilates.students.domain.StudentStatus;
import br.com.gerenciadorpilates.students.infrastructure.StudentLegalAcceptanceRepository;
import br.com.gerenciadorpilates.students.infrastructure.StudentRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PostgresCriticalFlowsIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17")
            .withDatabaseName("gerenciadorpilates_it")
            .withUsername("pilates_it")
            .withPassword("pilates_it");

    @DynamicPropertySource
    static void registerPostgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AppUserRepository appUserRepository;

    @Autowired
    private StudentRepository studentRepository;

    @Autowired
    private StudentLegalAcceptanceRepository studentLegalAcceptanceRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void shouldEnforceRoleSecurityAndBookingProgressUniquenessAndEditOnRealPostgres() throws Exception {
        AppUser instructor = new AppUser(
                UUID.randomUUID(),
                "instrutor.pg@test.local",
                "Instrutor PG",
                passwordEncoder.encode("Instrutor@123"),
                UserRole.INSTRUCTOR,
                true,
                Set.of(InstructorSpecialty.PILATES_APARELHOS)
        );
        appUserRepository.save(instructor);

        Student student = studentRepository.save(new Student(
                UUID.randomUUID(),
                "Aluno PG",
                "12345678901",
                "aluno.pg@test.local",
                "85999990001",
                LocalDate.of(1992, 5, 10),
                StudentStatus.ACTIVE,
                true
        ));

        String adminToken = loginAndGetToken("admin@test.local", "Admin@12345");
        String instructorToken = loginAndGetToken("instrutor.pg@test.local", "Instrutor@123");

        // RBAC: instructor cannot access ADMIN-only users endpoint
        mockMvc.perform(get("/api/v1/users")
                        .header("Authorization", "Bearer " + instructorToken))
                .andExpect(status().isForbidden());

        // Nighttime slot in studio timezone (21:30 GMT-3 = 00:30Z next day)
        String slotRequest = """
                {
                  "instructorUserId": "%s",
                  "requiredSpecialty": "PILATES_APARELHOS",
                  "startTime": "2026-12-20T00:30:00Z",
                  "endTime": "2026-12-20T01:30:00Z",
                  "capacity": 2
                }
                """.formatted(instructor.getId());

        String slotBody = mockMvc.perform(post("/api/v1/schedule-slots")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(APPLICATION_JSON)
                        .content(slotRequest))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID slotId = UUID.fromString(objectMapper.readTree(slotBody).get("id").asText());

        String bookingBody = mockMvc.perform(post("/api/v1/schedule-slots/{slotId}/bookings", slotId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(APPLICATION_JSON)
                        .content("{\"studentId\": \"%s\"}".formatted(student.getId())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID bookingId = UUID.fromString(objectMapper.readTree(bookingBody).get("id").asText());

        // Instructor day query on 2026-12-19 (studio GMT-3) must include the 21:30 slot with pending bookingProgressEntry
        mockMvc.perform(get("/api/v1/schedule-slots/instructor-day")
                        .header("Authorization", "Bearer " + instructorToken)
                        .param("date", "2026-12-19"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots[0].id").value(slotId.toString()))
                .andExpect(jsonPath("$.slots[0].bookings[0].clinicalSummary.bookingProgressEntry").isEmpty());

        // Create progress entry bound to bookingId
        String createEntryPayload = """
                {
                  "recordedAt": "2026-12-20T01:20:00Z",
                  "instructorNotes": "Evolucao inicial no Postgres real",
                  "flexibilityScore": 70,
                  "strengthScore": 75,
                  "painLevel": 1,
                  "bookingId": "%s"
                }
                """.formatted(bookingId);

        String entryBody = mockMvc.perform(post("/api/v1/students/{studentId}/progress-entries", student.getId())
                        .header("Authorization", "Bearer " + instructorToken)
                        .contentType(APPLICATION_JSON)
                        .content(createEntryPayload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bookingId").value(bookingId.toString()))
                .andReturn().getResponse().getContentAsString();
        UUID entryId = UUID.fromString(objectMapper.readTree(entryBody).get("id").asText());

        // Duplicate progress entry for same bookingId must return 409 Conflict
        mockMvc.perform(post("/api/v1/students/{studentId}/progress-entries", student.getId())
                        .header("Authorization", "Bearer " + instructorToken)
                        .contentType(APPLICATION_JSON)
                        .content(createEntryPayload))
                .andExpect(status().isConflict());

        // Edit existing progress entry via PUT
        String updateEntryPayload = """
                {
                  "instructorNotes": "Evolucao corrigida no Postgres real",
                  "flexibilityScore": 80,
                  "strengthScore": 85,
                  "painLevel": 0
                }
                """;
        mockMvc.perform(put("/api/v1/students/{studentId}/progress-entries/{entryId}", student.getId(), entryId)
                        .header("Authorization", "Bearer " + instructorToken)
                        .contentType(APPLICATION_JSON)
                        .content(updateEntryPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.instructorNotes").value("Evolucao corrigida no Postgres real"))
                .andExpect(jsonPath("$.flexibilityScore").value(80));

        // Instructor day query now reflects updated bookingProgressEntry
        mockMvc.perform(get("/api/v1/schedule-slots/instructor-day")
                        .header("Authorization", "Bearer " + instructorToken)
                        .param("date", "2026-12-19"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.slots[0].bookings[0].clinicalSummary.bookingProgressEntry.id").value(entryId.toString()))
                .andExpect(jsonPath("$.slots[0].bookings[0].clinicalSummary.bookingProgressEntry.instructorNotes")
                        .value("Evolucao corrigida no Postgres real"));
    }

    @Test
    void shouldValidateLegalAcceptancePdfAndPublicQrVerificationOnRealPostgres() throws Exception {
        Student student = studentRepository.save(new Student(
                UUID.randomUUID(),
                "Laura Juridico PG",
                "98765432100",
                "laura.pg@test.local",
                "85999990002",
                LocalDate.of(1990, 8, 15),
                StudentStatus.ACTIVE,
                true
        ));

        StudentLegalAcceptance acceptance = studentLegalAcceptanceRepository.save(new StudentLegalAcceptance(
                UUID.randomUUID(),
                student.getId(),
                StudentLegalTermType.LGPD_DATA_PROCESSING,
                List.of(StudentLegalTermType.LGPD_DATA_PROCESSING, StudentLegalTermType.WHATSAPP_COMMUNICATION),
                "Termo LGPD Consolidado",
                "v2026.12",
                "Consentimento",
                sha256("Texto oficial LGPD Postgres"),
                "Texto oficial LGPD Postgres",
                StudentLegalAcceptanceStatus.ACCEPTED,
                StudentLegalCollectionMethod.INTERNAL_RECORD,
                OffsetDateTime.now().minusMinutes(5).truncatedTo(ChronoUnit.SECONDS),
                "Aceite registrado em teste de integracao Postgres.",
                UUID.randomUUID(),
                "Administrador Teste",
                "127.0.0.1",
                "JUnit-Testcontainers",
                "sessao-pg",
                "internal-web-desktop"
        ));

        String adminToken = loginAndGetToken("admin@test.local", "Admin@12345");
        String verificationCode = sha256("%s|%s|%s|%s".formatted(
                acceptance.getId(),
                acceptance.getTermsVersion(),
                acceptance.getDocumentHash(),
                acceptance.getAcceptedAt().toInstant()
        )).substring(0, 16).toUpperCase();

        byte[] pdfBytes = mockMvc.perform(get("/api/v1/students/{studentId}/legal-acceptances/{acceptanceId}/document",
                        student.getId(), acceptance.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(pdfBytes, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("%PDF");

        mockMvc.perform(get("/api/v1/public/legal-acceptances/{acceptanceId}/verification", acceptance.getId())
                        .param("code", verificationCode))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(true))
                .andExpect(jsonPath("$.studentName").value("Laura Juridico PG"));

        mockMvc.perform(get("/api/v1/public/legal-acceptances/{acceptanceId}/verification", acceptance.getId())
                        .param("code", "INVALIDO00000000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verified").value(false));
    }

    @Test
    void shouldExecuteFullBillingLifecycleOnRealPostgres() throws Exception {
        Student student = studentRepository.save(new Student(
                UUID.randomUUID(),
                "Financeiro PG",
                "45678912300",
                "fin.pg@test.local",
                "85999990003",
                LocalDate.of(1988, 1, 20),
                StudentStatus.ACTIVE,
                true
        ));

        String adminToken = loginAndGetToken("admin@test.local", "Admin@12345");

        String planBody = mockMvc.perform(post("/api/v1/billing/plans")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Plano PG 8 Aulas",
                                  "priceAmount": 380.00,
                                  "billingCycleMonths": 1
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID planId = UUID.fromString(objectMapper.readTree(planBody).get("id").asText());

        String subBody = mockMvc.perform(post("/api/v1/billing/subscriptions")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "studentId": "%s",
                                  "planId": "%s",
                                  "startDate": "%s"
                                }
                                """.formatted(student.getId(), planId, LocalDate.now())))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        UUID subscriptionId = UUID.fromString(objectMapper.readTree(subBody).get("id").asText());

        String invBody = mockMvc.perform(post("/api/v1/billing/invoices/generate")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "subscriptionId": "%s",
                                  "dueDate": "%s"
                                }
                                """.formatted(subscriptionId, LocalDate.now().plusDays(5))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andReturn().getResponse().getContentAsString();
        UUID invoiceId = UUID.fromString(objectMapper.readTree(invBody).get("id").asText());

        mockMvc.perform(post("/api/v1/billing/invoices/{invoiceId}/payments", invoiceId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "amountPaid": 380.00,
                                  "paymentMethod": "PIX",
                                  "paidAt": "%s",
                                  "externalReference": "PIX-PG-001"
                                }
                                """.formatted(OffsetDateTime.now())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentMethod").value("PIX"));

        mockMvc.perform(get("/api/v1/billing/invoices/student/{studentId}", student.getId())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].status").value("PAID"));
    }

    private String loginAndGetToken(String email, String password) throws Exception {
        String response = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "%s",
                                  "password": "%s"
                                }
                                """.formatted(email, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("accessToken").asText();
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
